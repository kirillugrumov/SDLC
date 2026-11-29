package by.bsuir.laparyadom.waitlist;

import java.time.Instant;

/** Короткий сценарий для демонстрации FIFO-очереди из командной строки. */
public final class WaitlistDemo {
    private WaitlistDemo() {
    }

    public static void main(String[] args) {
        WaitlistService service = new WaitlistService();
        Instant now = Instant.parse("2026-11-29T10:00:00Z");

        service.createRequest("REQ-100", 1, RequestStatus.PUBLISHED);
        service.signUp("REQ-100", "volunteer-current", now);

        WaitlistService.WaitlistPosition first = service.joinWaitlist("REQ-100", "volunteer-first", now.plusSeconds(60));
        WaitlistService.WaitlistPosition second = service.joinWaitlist("REQ-100", "volunteer-second", now.plusSeconds(120));
        System.out.println("Queue positions: " + first.position() + ", " + second.position());

        WaitlistService.WaitlistEntryView offer = service.cancelParticipation(
                "REQ-100", "volunteer-current", now.plusSeconds(300));
        System.out.println("After cancellation, offer goes to: " + offer.volunteerId()
                + "; expires at " + offer.offerExpiresAt());
        System.out.println("In-app notification recipient: "
                + service.notificationsFor("volunteer-first").get(0).recipientId());

        WaitlistService.WaitlistEntryView next = service.declineOffer(
                offer.entryId(), "volunteer-first", now.plusSeconds(600));
        System.out.println("After decline, next offer goes to: " + next.volunteerId());

        service.acceptOffer(next.entryId(), "volunteer-second", now.plusSeconds(900));
        System.out.println("Final states: " + service.entries("REQ-100"));

        service.createRequest("REQ-101", 1, RequestStatus.PUBLISHED);
        service.signUp("REQ-101", "volunteer-current-2", now);
        service.joinWaitlist("REQ-101", "volunteer-expired", now.plusSeconds(60));
        service.joinWaitlist("REQ-101", "volunteer-after-expiry", now.plusSeconds(120));
        WaitlistService.WaitlistEntryView expiringOffer = service.cancelParticipation(
                "REQ-101", "volunteer-current-2", now.plusSeconds(300));
        int expiredCount = service.expireOffers(expiringOffer.offerExpiresAt());
        System.out.println("Expired offers processed: " + expiredCount);
        System.out.println("After expiry: " + service.entries("REQ-101"));
    }
}
