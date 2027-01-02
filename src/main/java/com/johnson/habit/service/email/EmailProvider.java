package com.johnson.habit.service.email;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Whoever carries our emails. Another one is another class with its own name in email.provider; nothing else in SquadUp
 * knows which it is.
 */
public interface EmailProvider {
    /** @param id the same for every try, so that the provider can recognise a repeat */
    record Email(UUID id, String from, String replyTo, String to, String subject, String html, String text, Map<String, String> headers) {
    }

    enum Result {
        /** The provider took it. That isn't the same as delivered. */
        ACCEPTED,
        /** This one may work later, or it isn't clear what happened. */
        TRY_LATER,
        /** Nothing gets through at the moment: a limit, the key or the sender. */
        PAUSE,
        /** It will never work. */
        REJECTED
    }

    /** @param problem for an admin to read, so without anything personal */
    record Answer(Result result, String providerId, String problem) {
    }

    enum News {
        /** The provider took it. */
        SENT, DELIVERED,
        /** The reader's mail server asked to wait. */
        DELAYED, BOUNCED, COMPLAINED, CLICKED, FAILED
    }

    /** @param permanent for a bounce: the address doesn't work at all */
    record Delivery(UUID emailId, News news, boolean permanent, Instant at) {
    }

    /**
     * @param id       the provider's own, the same when it is sent again
     * @param delivery null when it isn't about an email of ours, or of a type we don't use
     */
    record Report(String id, String type, Delivery delivery) {
    }

    String name();

    Answer send(Email email);

    /**
     * What the provider tells us afterwards. The sender of the request is only believed when its signature is right.
     *
     * @throws SecurityException when it isn't
     */
    Report read(Function<String, String> header, byte[] body, Instant now);
}
