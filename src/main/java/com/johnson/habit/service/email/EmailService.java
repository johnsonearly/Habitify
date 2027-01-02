package com.johnson.habit.service.email;

import com.johnson.habit.entity.EmailMessage;
import com.johnson.habit.entity.EmailPreference;
import com.johnson.habit.entity.EmailSwitch;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.entity.enums.EmailState;
import com.johnson.habit.repository.EmailMessageRepository;
import com.johnson.habit.repository.EmailSwitchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Puts emails in the queue. Nothing is sent here, so a slow or broken provider never holds up what someone was doing. */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class EmailService {
    static final String NO_POSTAL_ADDRESS = "Not set up: EMAIL_MAILING_ADDRESS, which this kind of email needs by law";

    private final EmailMessageRepository messages;
    private final EmailSwitchRepository switches;
    private final EmailPreferences preferences;
    private final EmailSettings settings;
    private final EmailRenderer renderer;
    private final EmailLinks links;

    /**
     * @param key      names the thing it is about. The database allows each once.
     * @param usefulFor after this long it isn't sent any more
     */
    public record Draft(EmailKind kind, String key, String subject, String previewText, EmailContent content, Duration usefulFor) {
    }

    public boolean send(UserEntity user, Draft draft, Instant now) {
        return send(user, draft, now, now);
    }

    /**
     * Whether it was queued. It isn't when they don't want it or when it was there already. When something it needs isn't set
     * up, a row without the text says so, for an admin to find.
     *
     * @param at from when it can go out
     */
    public boolean send(UserEntity user, Draft draft, Instant now, Instant at) {
        EmailKind kind = draft.kind();
        String address = user.getEmail() == null ? "" : user.getEmail().strip();
        if (address.isEmpty() || !isSwitchedOn(kind)) return false;
        EmailPreference preference = preferences.of(user);
        if (!preference.allows(kind.group()) || preferences.isSuppressed(address, kind)) return false;
        // Nobody can agree on behalf of an address that isn't theirs.
        if (kind.group().isCommercial() && user.getEmailVerifiedAt() == null) return false;
        if (messages.existsByDedupeKey(draft.key())) return false;
        String missing = missing(kind, address);
        if (missing != null) {
            log.warn("A {} email was held back: {}", kind, missing);
            EmailMessage message = message(user.getId(), address, draft, draft.subject().replace(EmailRenderer.NAME, firstName(user)), now, at);
            message.setState(EmailState.BLOCKED);
            message.setProblem(missing);
            messages.save(message);
            return false;
        }
        queue(user.getId(), address, firstName(user), preference, draft, now, at);
        return true;
    }

    private String missing(EmailKind kind, String address) {
        if (!settings.isReady()) return "Not set up: " + String.join(", ", settings.missing());
        if (!EmailSettings.isAddress(address)) return "This can't be an email address";
        return kind.group().isCommercial() && !settings.canSendCommercial() ? NO_POSTAL_ADDRESS : null;
    }

    /** To an address an admin typed in, whatever its owner chose: it's how they check that emails arrive. */
    public void sendTest(UserEntity admin, String address, Draft sample, Instant now) {
        queue(admin.getId(), address, firstName(admin), preferences.of(admin),
                new Draft(EmailKind.TEST, "test:" + UUID.randomUUID(), "[Test] " + sample.subject(), sample.previewText(), sample.content(), Duration.ofHours(1)), now, now);
    }

    private boolean isSwitchedOn(EmailKind kind) {
        return !kind.canBeSwitched() || switches.findById(kind).map(EmailSwitch::isEnabled).orElse(true);
    }

    private void queue(UUID userId, String address, String name, EmailPreference preference, Draft draft, Instant now, Instant at) {
        String subject = cut(draft.subject().replace(EmailRenderer.NAME, name));
        // Saved first, because its id is in the unsubscribe link.
        EmailMessage message = messages.save(message(userId, address, draft, subject, now, at));
        // Their personal link only ever goes to their own address. A test can go to anyone's.
        boolean isTheirs = address.equalsIgnoreCase(preference.getUser().getEmail() == null ? null : preference.getUser().getEmail().strip());
        String choices = isTheirs ? links.preferences(preference) : links.to("/settings");
        EmailRenderer.Rendered rendered = renderer.render(subject, draft.previewText(), draft.content(), name,
                new EmailRenderer.Footer(reason(draft.kind()), choices, draft.kind().group().isOptional() ? links.stop(preference, message.getId()) : null));
        message.setHtml(rendered.html());
        message.setPlainText(rendered.text());
    }

    private static EmailMessage message(UUID userId, String address, Draft draft, String subject, Instant now, Instant at) {
        EmailMessage message = new EmailMessage();
        message.setUserId(userId);
        message.setKind(draft.kind());
        message.setDedupeKey(draft.key());
        message.setToAddress(address);
        message.setSubject(cut(subject));
        message.setCreatedAt(now);
        message.setNextAttemptAt(at);
        message.setExpiresAt(at.plus(draft.usefulFor()));
        return message;
    }

    static String reason(EmailKind kind) {
        return switch (kind.group()) {
            case ACCOUNT -> kind == EmailKind.TEST ? "This is a test that an admin sent from SquadUp." : "You get this because this address was used to sign up for SquadUp.";
            case REMINDERS -> "You get this because you asked for reminder emails.";
            case EVENT -> "You get this because you're in this event.";
            case SUMMARY -> "You get this because you asked for your week by email.";
            case ACHIEVEMENTS -> "You get this because you asked for emails about your achievements.";
            case SQUAD -> "You get this because you asked for emails about your squad.";
            case NEWS -> throw new IllegalArgumentException("There are no newsletters");
        };
    }

    /**
     * Without a usable name: "there", as in "Hi there". Only letters are kept, because nobody checks that an address
     * belongs to who signed up with it: a "name" must not be able to carry a link to a stranger.
     */
    static String firstName(UserEntity user) {
        String name = (user.getName() == null ? "" : user.getName().strip().split("\\s+")[0]).replaceAll("[^\\p{L}\\p{M}'’-]", "");
        return name.isEmpty() || name.length() > 30 || name.equals("null") ? "there" : name;
    }

    static String cut(String subject) {
        String line = subject.replaceAll("\\s+", " ").strip();
        return line.length() <= 200 ? line : line.substring(0, 199) + "…";
    }
}
