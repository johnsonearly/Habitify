package com.johnson.habit.service.email;

import com.johnson.habit.entity.*;
import com.johnson.habit.entity.enums.EmailState;
import com.johnson.habit.repository.*;
import com.johnson.habit.service.email.EmailProvider.Answer;
import com.johnson.habit.service.email.EmailProvider.Email;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Hands waiting emails to the provider. Each is claimed first, and every try carries the same id, which the provider
 * recognises for a day. So a restart in the middle, or a second server, doesn't send anything twice.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EmailDispatcher {
    private static final Duration[] WAITS = {Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30), Duration.ofHours(2), Duration.ofHours(6)};
    private static final Duration PAUSE = Duration.ofMinutes(15);
    /** Claimed this long ago, its server must have stopped. */
    private static final Duration STUCK = Duration.ofMinutes(10);
    /** A bit less than the 24 hours in which the provider knows a repeat when it sees one. */
    private static final Duration SAFE_TO_REPEAT = Duration.ofHours(23);

    private final EmailMessageRepository messages;
    private final EmailPreferenceRepository preferences;
    private final EmailPreferences choices;
    private final EmailSettings settings;
    private final EmailProvider provider;
    private final EmailLinks links;
    private final TransactionTemplate tx;

    private volatile Instant pausedUntil = Instant.EPOCH;
    private volatile String problem;

    /** Why nothing goes out at the moment, or null. */
    public String problem() {
        return problem;
    }

    public void sendDue(Instant now) {
        if (!settings.isReady()) return;
        for (UUID id : messages.findStuck(now.minus(STUCK))) tryLater(id, "The server stopped while sending", now);
        if (now.isBefore(pausedUntil)) return;
        for (UUID id : messages.findDue(now)) {
            if (messages.claim(id, now) == 0) continue; // someone else has it
            try {
                if (!deliver(id, now)) return;
                Thread.sleep(settings.getPauseMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                // One broken message must not hold up the others.
                log.error("Couldn't send email {}", id, e);
                tryLater(id, "Something went wrong here", now);
            }
        }
    }

    /** False when there is no point in trying the next one now. */
    private boolean deliver(UUID id, Instant now) {
        Email email = tx.execute(status -> prepare(id, now));
        if (email == null) return true;
        Answer answer = provider.send(email);
        switch (answer.result()) {
            case ACCEPTED -> tx.executeWithoutResult(status -> messages.findForUpdate(id).ifPresent(message -> {
                message.setAcceptedAt(now);
                message.setProviderId(answer.providerId());
                message.setProblem(null);
                // The provider's news can be faster than its answer.
                if (message.getState() == EmailState.SENDING) message.setState(EmailState.ACCEPTED);
                empty(message);
            }));
            case TRY_LATER -> tryLater(id, answer.problem(), now);
            case REJECTED -> finish(id, EmailState.FAILED, answer.problem());
            case PAUSE -> {
                pause(id, answer.problem(), now);
                return false;
            }
        }
        problem = null;
        return true;
    }

    /** What to send, or null when it's too late or no longer wanted. Asked again here, because it may have waited. */
    private Email prepare(UUID id, Instant now) {
        EmailMessage message = messages.findForUpdate(id).orElseThrow();
        EmailPreference preference = preferences.findByUserId(message.getUserId()).orElse(null);
        boolean wanted = preference != null && preference.allows(message.getKind().group());
        if (!wanted || choices.isSuppressed(message.getToAddress(), message.getKind())) {
            neverTried(message);
            close(message, EmailState.CANCELLED, "They no longer want it, or nothing is sent to this address");
            return null;
        }
        if (now.isAfter(message.getExpiresAt())) {
            neverTried(message);
            close(message, EmailState.FAILED, "It was too late to be useful");
            return null;
        }
        if (message.getKind().group().isCommercial() && !settings.canSendCommercial()) {
            neverTried(message);
            close(message, EmailState.BLOCKED, EmailService.NO_POSTAL_ADDRESS);
            return null;
        }
        Map<String, String> headers = switch (message.getKind().group()) {
            case ACCOUNT -> Map.of();
            default -> links.unsubscribeHeaders(preference, id);
        };
        return new Email(id, settings.sender(), settings.replyAddress(), message.getToAddress(), message.getSubject(), message.getHtml(), message.getPlainText(), headers);
    }

    private void tryLater(UUID id, String why, Instant now) {
        tx.executeWithoutResult(status -> messages.findForUpdate(id).filter(message -> message.getState() == EmailState.SENDING).ifPresent(message -> {
            if (message.getAttempts() >= WAITS.length || message.getFirstTriedAt().isBefore(now.minus(SAFE_TO_REPEAT))) {
                // The words are kept until it expires, in case an admin wants to try again.
                message.setState(EmailState.FAILED);
                message.setProblem(why);
                return;
            }
            message.setNextAttemptAt(now.plus(WAITS[message.getAttempts()]));
            message.setAttempts(message.getAttempts() + 1);
            message.setProblem(why);
            message.setState(EmailState.QUEUED);
        }));
    }

    /** Not this email's fault, so it isn't held against it. */
    private void pause(UUID id, String why, Instant now) {
        log.warn("Emails are paused for {} minutes: {}", PAUSE.toMinutes(), why);
        problem = why;
        pausedUntil = now.plus(PAUSE);
        tx.executeWithoutResult(status -> messages.findForUpdate(id).filter(message -> message.getState() == EmailState.SENDING).ifPresent(message -> {
            message.setNextAttemptAt(pausedUntil);
            message.setProblem(why);
            message.setState(EmailState.QUEUED);
            neverTried(message);
        }));
    }

    /** It certainly didn't go out. Only after an unclear try does the day for repeating it keep counting. */
    private static void neverTried(EmailMessage message) {
        if (message.getAttempts() == 0) message.setFirstTriedAt(null);
    }

    private void finish(UUID id, EmailState state, String why) {
        tx.executeWithoutResult(status -> messages.findForUpdate(id).ifPresent(message -> close(message, state, why)));
    }

    private static void close(EmailMessage message, EmailState state, String why) {
        message.setState(state);
        message.setProblem(why);
        empty(message);
    }

    private static void empty(EmailMessage message) {
        message.setHtml(null);
        message.setPlainText(null);
    }
}
