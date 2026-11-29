package by.bsuir.laparyadom.waitlist;

import java.time.Instant;

/** Элемент листа ожидания и его переходы состояний. */
public final class WaitlistEntry {
    public enum State {
        WAITING,
        OFFERED,
        ACCEPTED,
        DECLINED,
        EXPIRED,
        WITHDRAWN
    }

    private final long id;
    private final String requestId;
    private final String volunteerId;
    private final Instant joinedAt;
    private State state = State.WAITING;
    private Instant offerExpiresAt;

    WaitlistEntry(long id, String requestId, String volunteerId, Instant joinedAt) {
        this.id = id;
        this.requestId = requestId;
        this.volunteerId = volunteerId;
        this.joinedAt = joinedAt;
    }

    public long id() {
        return id;
    }

    public String requestId() {
        return requestId;
    }

    public String volunteerId() {
        return volunteerId;
    }

    public Instant joinedAt() {
        return joinedAt;
    }

    public State state() {
        return state;
    }

    public Instant offerExpiresAt() {
        return offerExpiresAt;
    }

    void offerUntil(Instant expiresAt) {
        requireState(State.WAITING);
        state = State.OFFERED;
        offerExpiresAt = expiresAt;
    }

    void accept() {
        requireState(State.OFFERED);
        state = State.ACCEPTED;
    }

    void decline() {
        requireState(State.OFFERED);
        state = State.DECLINED;
    }

    void expire() {
        requireState(State.OFFERED);
        state = State.EXPIRED;
    }

    void withdraw() {
        requireState(State.WAITING);
        state = State.WITHDRAWN;
    }

    private void requireState(State expected) {
        if (state != expected) {
            throw new RuleViolationException(
                    "Недопустимый переход элемента очереди " + id + ": " + state + " → " + expected);
        }
    }
}
