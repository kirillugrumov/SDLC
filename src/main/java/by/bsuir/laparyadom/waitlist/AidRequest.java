package by.bsuir.laparyadom.waitlist;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Агрегат заявки: вместимость, активные участия и очередь ожидания. */
public final class AidRequest {
    private final String id;
    private final int capacity;
    private RequestStatus status;
    private final Map<String, Participation> participations = new LinkedHashMap<>();
    private final Map<Long, WaitlistEntry> waitlistEntries = new LinkedHashMap<>();

    AidRequest(String id, int capacity, RequestStatus status) {
        if (id == null || id.isBlank()) {
            throw new RuleViolationException("Идентификатор заявки обязателен");
        }
        if (capacity < 1 || capacity > 20) {
            throw new RuleViolationException("Число мест должно быть от 1 до 20");
        }
        this.id = id;
        this.capacity = capacity;
        this.status = status;
    }

    public String id() {
        return id;
    }

    public int capacity() {
        return capacity;
    }

    public RequestStatus status() {
        return status;
    }

    void changeStatus(RequestStatus newStatus) {
        this.status = newStatus;
    }

    public int availablePlaces() {
        long offeredPlaces = waitlistEntries.values().stream()
                .filter(entry -> entry.state() == WaitlistEntry.State.OFFERED)
                .count();
        return capacity - participations.size() - (int) offeredPlaces;
    }

    boolean hasParticipation(String volunteerId) {
        return participations.containsKey(volunteerId);
    }

    Participation addParticipation(String volunteerId, Instant createdAt) {
        Participation participation = new Participation(volunteerId, createdAt);
        participations.put(volunteerId, participation);
        if (status == RequestStatus.PUBLISHED) {
            status = RequestStatus.IN_PROGRESS;
        }
        return participation;
    }

    Participation removeParticipation(String volunteerId) {
        return participations.remove(volunteerId);
    }

    List<WaitlistEntry> waitingEntries() {
        List<WaitlistEntry> entries = new ArrayList<>(waitlistEntries.values());
        entries.removeIf(entry -> entry.state() != WaitlistEntry.State.WAITING);
        entries.sort(Comparator.comparing(WaitlistEntry::joinedAt).thenComparingLong(WaitlistEntry::id));
        return entries;
    }

    List<WaitlistEntry> entries() {
        return List.copyOf(waitlistEntries.values());
    }

    WaitlistEntry entry(long entryId) {
        return waitlistEntries.get(entryId);
    }

    void addEntry(WaitlistEntry entry) {
        waitlistEntries.put(entry.id(), entry);
    }

    boolean hasActiveEntry(String volunteerId) {
        return waitlistEntries.values().stream()
                .anyMatch(entry -> entry.volunteerId().equals(volunteerId)
                        && (entry.state() == WaitlistEntry.State.WAITING
                        || entry.state() == WaitlistEntry.State.OFFERED));
    }

}
