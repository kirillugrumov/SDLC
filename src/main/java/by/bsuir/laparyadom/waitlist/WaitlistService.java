package by.bsuir.laparyadom.waitlist;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Прототип прикладного сервиса очереди.
 * Синхронизация по агрегату имитирует сериализацию операций по заявке;
 * в целевой версии её заменяет транзакция PostgreSQL.
 */
public final class WaitlistService {
    private static final Duration OFFER_DURATION = Duration.ofHours(12);

    private final Map<String, AidRequest> requests = new ConcurrentHashMap<>();
    private final Map<Long, String> entryToRequest = new ConcurrentHashMap<>();
    private final AtomicLong entryIds = new AtomicLong(1);
    private final List<NotificationEvent> notifications = new CopyOnWriteArrayList<>();

    public AidRequest createRequest(String requestId, int capacity, RequestStatus status) {
        AidRequest request = new AidRequest(requestId, capacity, status);
        if (requests.putIfAbsent(requestId, request) != null) {
            throw new RuleViolationException("Заявка уже существует: " + requestId);
        }
        return request;
    }

    public Participation signUp(String requestId, String volunteerId, Instant now) {
        AidRequest request = request(requestId);
        synchronized (request) {
            requireAccepting(request);
            requireVolunteerId(volunteerId);
            if (request.hasParticipation(volunteerId) || request.hasActiveEntry(volunteerId)) {
                throw new RuleViolationException("Для этой заявки уже существует активная запись волонтёра");
            }
            if (request.availablePlaces() <= 0) {
                throw new RuleViolationException("Свободных мест нет; можно встать в лист ожидания");
            }
            return request.addParticipation(volunteerId, now);
        }
    }

    public WaitlistPosition joinWaitlist(String requestId, String volunteerId, Instant now) {
        AidRequest request = request(requestId);
        synchronized (request) {
            requireAccepting(request);
            requireVolunteerId(volunteerId);
            if (request.availablePlaces() > 0) {
                throw new RuleViolationException("Есть свободные места; используйте обычную запись");
            }
            if (request.hasParticipation(volunteerId) || request.hasActiveEntry(volunteerId)) {
                throw new RuleViolationException("Для этой заявки уже существует активная запись волонтёра");
            }
            WaitlistEntry entry = new WaitlistEntry(entryIds.getAndIncrement(), requestId, volunteerId, now);
            request.addEntry(entry);
            entryToRequest.put(entry.id(), requestId);
            int position = request.waitingEntries().size();
            return new WaitlistPosition(entry.id(), position, entry.state());
        }
    }

    public WaitlistEntryView cancelParticipation(String requestId, String volunteerId, Instant now) {
        AidRequest request = request(requestId);
        synchronized (request) {
            if (request.removeParticipation(volunteerId) == null) {
                throw new RuleViolationException("Активная запись волонтёра не найдена");
            }
            WaitlistEntry offered = null;
            if (request.status().acceptsVolunteers()) {
                offered = offerNext(request, now);
            }
            return offered == null ? null : view(offered);
        }
    }

    public Participation acceptOffer(long entryId, String volunteerId, Instant now) {
        AidRequest request = requestForEntry(entryId);
        synchronized (request) {
            WaitlistEntry entry = requireOffer(request, entryId, volunteerId);
            if (!now.isBefore(entry.offerExpiresAt())) {
                entry.expire();
                offerNext(request, now);
                throw new RuleViolationException("Срок предложения истёк; место передано следующему ожидающему");
            }
            requireAccepting(request);
            entry.accept();
            return request.addParticipation(volunteerId, now);
        }
    }

    public WaitlistEntryView declineOffer(long entryId, String volunteerId, Instant now) {
        AidRequest request = requestForEntry(entryId);
        synchronized (request) {
            WaitlistEntry entry = requireOffer(request, entryId, volunteerId);
            if (!now.isBefore(entry.offerExpiresAt())) {
                entry.expire();
                offerNext(request, now);
                throw new RuleViolationException("Срок предложения истёк; место передано следующему ожидающему");
            }
            entry.decline();
            WaitlistEntry next = offerNext(request, now);
            return next == null ? null : view(next);
        }
    }

    public void withdrawWaitlistEntry(long entryId, String volunteerId) {
        AidRequest request = requestForEntry(entryId);
        synchronized (request) {
            WaitlistEntry entry = request.entry(entryId);
            if (entry == null || !entry.volunteerId().equals(volunteerId)) {
                throw new RuleViolationException("Запись очереди не найдена для этого волонтёра");
            }
            entry.withdraw();
        }
    }

    public int expireOffers(Instant now) {
        int expiredCount = 0;
        for (AidRequest request : requests.values()) {
            synchronized (request) {
                List<WaitlistEntry> expired = request.entries().stream()
                        .filter(entry -> entry.state() == WaitlistEntry.State.OFFERED)
                        .filter(entry -> !now.isBefore(entry.offerExpiresAt()))
                        .sorted(Comparator.comparing(WaitlistEntry::joinedAt).thenComparingLong(WaitlistEntry::id))
                        .toList();
                for (WaitlistEntry entry : expired) {
                    entry.expire();
                    expiredCount++;
                    if (request.status().acceptsVolunteers()) {
                        offerNext(request, now);
                    }
                }
            }
        }
        return expiredCount;
    }

    public List<WaitlistEntryView> entries(String requestId) {
        AidRequest request = request(requestId);
        synchronized (request) {
            return request.entries().stream().map(this::view).toList();
        }
    }

    public List<NotificationEvent> notificationsFor(String recipientId) {
        return notifications.stream()
                .filter(event -> event.recipientId().equals(recipientId))
                .toList();
    }

    private WaitlistEntry offerNext(AidRequest request, Instant now) {
        if (!request.status().acceptsVolunteers() || request.availablePlaces() <= 0) {
            return null;
        }
        List<WaitlistEntry> waiting = request.waitingEntries();
        if (waiting.isEmpty()) {
            return null;
        }
        WaitlistEntry next = waiting.get(0);
        next.offerUntil(now.plus(OFFER_DURATION));
        notifications.add(new NotificationEvent(
                "WAITLIST_OFFER",
                request.id(),
                next.volunteerId(),
                "Освободилось место; ответьте до " + next.offerExpiresAt(),
                now));
        return next;
    }

    private WaitlistEntry requireOffer(AidRequest request, long entryId, String volunteerId) {
        WaitlistEntry entry = request.entry(entryId);
        if (entry == null || !entry.volunteerId().equals(volunteerId)) {
            throw new RuleViolationException("Предложение не найдено для этого волонтёра");
        }
        if (entry.state() != WaitlistEntry.State.OFFERED) {
            throw new RuleViolationException("Предложение уже обработано или неактивно");
        }
        return entry;
    }

    private WaitlistEntryView view(WaitlistEntry entry) {
        AidRequest request = request(entry.requestId());
        List<WaitlistEntry> waiting = request.waitingEntries();
        int position = 0;
        if (entry.state() == WaitlistEntry.State.WAITING) {
            for (int i = 0; i < waiting.size(); i++) {
                if (waiting.get(i).id() == entry.id()) {
                    position = i + 1;
                    break;
                }
            }
        }
        return new WaitlistEntryView(entry.id(), entry.requestId(), entry.volunteerId(),
                entry.state(), position, entry.joinedAt(), entry.offerExpiresAt());
    }

    private AidRequest requestForEntry(long entryId) {
        String requestId = entryToRequest.get(entryId);
        if (requestId == null) {
            throw new RuleViolationException("Запись очереди не найдена: " + entryId);
        }
        return request(requestId);
    }

    private AidRequest request(String requestId) {
        AidRequest request = requests.get(requestId);
        if (request == null) {
            throw new RuleViolationException("Заявка не найдена: " + requestId);
        }
        return request;
    }

    private void requireAccepting(AidRequest request) {
        if (!request.status().acceptsVolunteers()) {
            throw new RuleViolationException("Заявка не принимает участников: " + request.status());
        }
    }

    private void requireVolunteerId(String volunteerId) {
        if (volunteerId == null || volunteerId.isBlank()) {
            throw new RuleViolationException("Идентификатор волонтёра обязателен");
        }
    }

    public record WaitlistPosition(long entryId, int position, WaitlistEntry.State state) {
    }

    public record WaitlistEntryView(long entryId, String requestId, String volunteerId,
                                    WaitlistEntry.State state, int position,
                                    Instant joinedAt, Instant offerExpiresAt) {
    }
}
