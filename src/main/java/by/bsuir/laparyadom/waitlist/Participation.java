package by.bsuir.laparyadom.waitlist;

import java.time.Instant;

/** Активное занятие одного места волонтёром. */
public record Participation(String volunteerId, Instant createdAt) {
}
