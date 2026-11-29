package by.bsuir.laparyadom.waitlist;

/** Состояния заявки, которые влияют на возможность записаться или ожидать место. */
public enum RequestStatus {
    PUBLISHED,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED,
    EXPIRED;

    public boolean acceptsVolunteers() {
        return this == PUBLISHED || this == IN_PROGRESS;
    }
}
