package com.johnson.habit.service.email;

import com.johnson.habit.entity.EmailMessage;
import com.johnson.habit.entity.EmailSuppression;
import com.johnson.habit.entity.EmailWebhookEvent;
import com.johnson.habit.entity.EmailWebhookEvent.Outcome;
import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.entity.enums.EmailState;
import com.johnson.habit.repository.EmailMessageRepository;
import com.johnson.habit.repository.EmailWebhookEventRepository;
import com.johnson.habit.service.email.EmailProvider.Delivery;
import com.johnson.habit.service.email.EmailProvider.Report;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

/** What became of an email, as told by the provider. The same report twice, or in another order, changes nothing. */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class EmailWebhooks {
    private final EmailMessageRepository messages;
    private final EmailWebhookEventRepository events;
    private final EmailPreferences preferences;

    /** Only counted: anyone can send an unsigned one, so they must not be able to fill the database. */
    private final AtomicLong refused = new AtomicLong();
    private volatile Instant lastRefused;

    public void take(Report report, Instant now) {
        EmailWebhookEvent known = events.findById(report.id()).orElse(null);
        if (known != null && known.getOutcome() != Outcome.FAILED) return;
        Delivery delivery = report.delivery();
        EmailMessage message = delivery == null ? null : messages.findForUpdate(delivery.emailId()).orElse(null);
        if (message != null) apply(message, delivery);
        save(report, message == null ? Outcome.IGNORED : Outcome.DONE, null, now);
    }

    /** Kept for an admin to see, apart from whatever was undone. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failed(Report report, RuntimeException e, Instant now) {
        log.error("Couldn't take in report {} ({})", report.id(), report.type(), e);
        if (events.findById(report.id()).filter(known -> known.getOutcome() != Outcome.FAILED).isPresent()) return;
        // Only what kind of error: its message can hold an address.
        save(report, Outcome.FAILED, e.getClass().getSimpleName(), now);
    }

    public void refused(Instant now) {
        long count = refused.incrementAndGet();
        lastRefused = now;
        if (count == 1 || count % 100 == 0) log.warn("{} email reports were refused since the start, because their signature isn't right", count);
    }

    public long refusedCount() {
        return refused.get();
    }

    public Instant lastRefused() {
        return lastRefused;
    }

    private void save(Report report, Outcome outcome, String problem, Instant now) {
        EmailWebhookEvent event = new EmailWebhookEvent();
        event.setId(report.id());
        event.setType(report.type());
        event.setMessageId(report.delivery() == null ? null : report.delivery().emailId());
        event.setOutcome(outcome);
        event.setProblem(problem);
        event.setReceivedAt(now);
        events.save(event);
    }

    private void apply(EmailMessage message, Delivery delivery) {
        switch (delivery.news()) {
            // Also when our own try seemed to fail: the provider has it, so another try would be a second copy.
            case SENT -> {
                if (message.getAcceptedAt() == null) message.setAcceptedAt(delivery.at());
                if (isOnItsWay(message)) out(message, EmailState.ACCEPTED);
            }
            case DELAYED -> {
                if (message.getDelayedAt() == null) message.setDelayedAt(delivery.at());
                if (isOnItsWay(message)) out(message, EmailState.ACCEPTED);
            }
            case DELIVERED -> {
                if (message.getDeliveredAt() == null) message.setDeliveredAt(delivery.at());
                if (isOnItsWay(message) || message.getState() == EmailState.ACCEPTED || message.getState() == EmailState.FAILED) out(message, EmailState.DELIVERED);
            }
            case BOUNCED -> {
                if (message.getBouncedAt() == null) message.setBouncedAt(delivery.at());
                if (message.getState() != EmailState.COMPLAINED) out(message, EmailState.BOUNCED);
                if (delivery.permanent()) preferences.suppress(message.getToAddress(), EmailSuppression.Reason.BOUNCED);
            }
            case COMPLAINED -> {
                if (message.getComplainedAt() == null) message.setComplainedAt(delivery.at());
                out(message, EmailState.COMPLAINED);
                // A test goes to whichever address an admin typed in, so it says nothing about the admin's own choices.
                if (message.getKind() == EmailKind.TEST) {
                    preferences.suppress(message.getToAddress(), EmailSuppression.Reason.COMPLAINED);
                } else preferences.complained(message.getUserId(), message.getToAddress());
            }
            case CLICKED -> {
                if (message.getClickedAt() == null) message.setClickedAt(delivery.at());
            }
            case FAILED -> {
                if (isOnItsWay(message) || message.getState() == EmailState.ACCEPTED) {
                    out(message, EmailState.FAILED);
                    message.setProblem("The provider took it but didn't send it");
                }
            }
        }
    }

    private static boolean isOnItsWay(EmailMessage message) {
        return message.getState() == EmailState.SENDING || message.getState() == EmailState.QUEUED;
    }

    private static void out(EmailMessage message, EmailState state) {
        message.setState(state);
        message.setProblem(null);
        message.setHtml(null);
        message.setPlainText(null);
    }
}
