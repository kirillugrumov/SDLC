package by.bsuir.laparyadom.waitlist;

import java.time.Instant;

/** Событие внутреннего уведомления, создаваемое при предложении места. */
public record NotificationEvent(String type, String requestId, String recipientId,
                                String message, Instant createdAt) {
}
