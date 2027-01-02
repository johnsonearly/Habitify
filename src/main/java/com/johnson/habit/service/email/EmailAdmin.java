package com.johnson.habit.service.email;

import com.johnson.habit.dto.email.AdminEmailDTO.*;
import com.johnson.habit.entity.EmailMessage;
import com.johnson.habit.entity.EmailSwitch;
import com.johnson.habit.entity.EmailWebhookEvent;
import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.entity.enums.EmailState;
import com.johnson.habit.repository.EmailMessageRepository;
import com.johnson.habit.repository.EmailSwitchRepository;
import com.johnson.habit.repository.EmailWebhookEventRepository;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.Admins;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/** Keeping an eye on emails: what became of them, trying again, and checking that they arrive. Only for admins (SecurityConfig). */
@Service
@RequiredArgsConstructor
@Transactional
public class EmailAdmin {
    private static final int PAGE = 50;
    private static final int TESTS_PER_HOUR = 20;

    private final EmailMessageRepository messages;
    private final EmailWebhookEventRepository reports;
    private final EmailSwitchRepository switches;
    private final UserRepository users;
    private final EmailSettings settings;
    private final EmailProvider provider;
    private final EmailDispatcher dispatcher;
    private final EmailWebhooks webhooks;
    private final EmailPreferences preferences;
    private final EmailService emails;
    private final SampleEmails samples;
    private final Admins admins;

    @Transactional(readOnly = true)
    public Overview overview() {
        Sender sender = new Sender(provider.name(), settings.isReady(), settings.missing(), settings.isReady() ? settings.sender().replace("\"", "") : null,
                settings.replyAddress(), settings.supportContact(), settings.postalAddress() != null, settings.hasWebhook(), dispatcher.problem());
        EmailWebhookEvent last = reports.findFirstByOrderByReceivedAtDesc();
        Map<EmailState, Long> counts = new EnumMap<>(EmailState.class);
        messages.countByState().forEach(count -> counts.put(count.getState(), count.getTotal()));
        return new Overview(sender, new Webhook(last == null ? null : last.getReceivedAt(), webhooks.refusedCount(), webhooks.lastRefused()), counts);
    }

    /** @param states empty for all of them, @param page from 0 */
    @Transactional(readOnly = true)
    public Messages messages(Set<EmailState> states, int page) {
        PageRequest wanted = PageRequest.of(Math.clamp(page, 0, 10_000), PAGE);
        Page<EmailMessage> found = states == null || states.isEmpty() ? messages.findAllByOrderByCreatedAtDesc(wanted)
                : messages.findAllByStateInOrderByCreatedAtDesc(states, wanted);
        Instant now = Instant.now();
        return new Messages(found.map(message -> describe(message, now)).getContent(), found.getNumber(), found.getTotalPages(), found.getTotalElements());
    }

    private Message describe(EmailMessage m, Instant now) {
        return new Message(m.getId(), m.getKind(), m.getState(), EmailPreferences.hidden(m.getToAddress()), m.getAttempts(), m.getProblem(), m.getCreatedAt(),
                m.getState() == EmailState.QUEUED ? m.getNextAttemptAt() : null, m.getAcceptedAt(), m.getDelayedAt(), m.getDeliveredAt(), canRetry(m, now));
    }

    /** Only after a problem that can pass, and while the email is still of use. What the provider refused for good has no text any more. */
    private static boolean canRetry(EmailMessage message, Instant now) {
        return message.getState() == EmailState.FAILED && message.getHtml() != null && now.isBefore(message.getExpiresAt());
    }

    public Message retry(String admin, UUID id) {
        EmailMessage message = messages.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Email not found"));
        Instant now = Instant.now();
        if (!canRetry(message, now)) throw ApiException.conflict("Trying this one again wouldn't help");
        if (preferences.isSuppressed(message.getToAddress(), message.getKind())) throw ApiException.conflict("Nothing is sent to this address any more");
        message.setState(EmailState.QUEUED);
        message.setAttempts(0);
        message.setFirstTriedAt(null);
        message.setNextAttemptAt(now);
        admins.record(admin, "EMAIL_RETRIED", id, message.getKind().name());
        return describe(message, now);
    }

    @Transactional(readOnly = true)
    public List<WebhookProblem> webhookProblems() {
        return reports.findTop50ByOutcomeOrderByReceivedAtDesc(EmailWebhookEvent.Outcome.FAILED).stream()
                .map(event -> new WebhookProblem(event.getId(), event.getType(), event.getMessageId(), event.getProblem(), event.getReceivedAt())).toList();
    }

    public void test(String admin, EmailKind kind, String address) {
        if (!settings.isReady()) throw ApiException.conflict("Emails aren't set up yet");
        if (!EmailSettings.isAddress(address)) throw ApiException.badRequest("That can't be an email address");
        Instant now = Instant.now();
        if (messages.countByKindAndCreatedAtAfter(EmailKind.TEST, now.minus(Duration.ofHours(1))) >= TESTS_PER_HOUR) {
            throw ApiException.conflict("That's a lot of tests. Try again in an hour");
        }
        emails.sendTest(users.findByUsername(admin), address.strip(), samples.of(kind), now);
        admins.record(admin, "EMAIL_TESTED", null, kind.name());
    }

    @Transactional(readOnly = true)
    public List<Automatic> automatic() {
        Map<EmailKind, Boolean> saved = switches.findAll().stream().collect(Collectors.toMap(EmailSwitch::getKind, EmailSwitch::isEnabled));
        return Arrays.stream(EmailKind.values()).filter(EmailKind::canBeSwitched).map(kind -> new Automatic(kind, saved.getOrDefault(kind, true))).toList();
    }

    public List<Automatic> turn(String admin, EmailKind kind, boolean enabled) {
        if (!kind.canBeSwitched()) throw ApiException.badRequest("That one can't be switched off");
        EmailSwitch saved = switches.findById(kind).orElseGet(EmailSwitch::new);
        saved.setKind(kind);
        saved.setEnabled(enabled);
        switches.saveAndFlush(saved);
        admins.record(admin, enabled ? "AUTOMATIC_EMAIL_ON" : "AUTOMATIC_EMAIL_OFF", null, kind.name());
        return automatic();
    }
}
