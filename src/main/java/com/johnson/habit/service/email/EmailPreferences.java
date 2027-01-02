package com.johnson.habit.service.email;

import com.johnson.habit.dto.email.EmailLinkDTO;
import com.johnson.habit.dto.email.EmailPreferencesDTO;
import com.johnson.habit.entity.*;
import com.johnson.habit.entity.enums.ConsentSource;
import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.entity.enums.EmailKind.Group;
import com.johnson.habit.repository.*;
import com.johnson.habit.response.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/** What people want to get, and the proof that they asked for it. */
@Service
@RequiredArgsConstructor
@Transactional
public class EmailPreferences {
    /** What the box at sign-up says, which starts out empty. The website shows the same words (src/utils/emailConsent.ts). */
    public static final String SIGN_UP_WORDING = "Email me when my character evolves, when I earn an achievement and when my squad reaches its goal. I can unsubscribe at any time.";
    /** What it says next to each choice in the settings, also in emailConsent.ts. */
    private static final Map<Group, String> WORDING = Map.of(
            Group.REMINDERS, "Habit reminders by email. One email at my time, when something I planned isn't done yet.",
            Group.EVENT, "Emails about events I'm in: when I join, when it starts and how it ended.",
            Group.SUMMARY, "My week by email: what I did and what's next.",
            Group.ACHIEVEMENTS, "Emails when my character evolves or I earn an achievement.",
            Group.SQUAD, "Emails when my squad reaches its weekly goal.");
    /** Nobody wants a reminder in the middle of the night. */
    private static final LocalTime EARLIEST = LocalTime.of(5, 0);
    private static final LocalTime LATEST = LocalTime.of(22, 0);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final EmailPreferenceRepository preferences;
    private final EmailConsentRepository consents;
    private final EmailSuppressionRepository suppressions;
    private final EmailMessageRepository messages;
    private final NotificationPreferenceRepository notifications;
    private final HabitRepository habits;
    private final UserRepository users;
    private final EmailSettings settings;

    /** Makes them for someone who has none yet: nothing but news about an event they join. */
    public EmailPreference of(UserEntity user) {
        return preferences.findByUserId(user.getId()).orElseGet(() -> {
            // Locked so two first times at once don't both create the row.
            UserEntity locked = users.findByUsernameForUpdate(user.getUsername());
            return preferences.findByUserId(user.getId()).orElseGet(() -> {
                EmailPreference created = new EmailPreference();
                created.setUser(locked);
                created.setToken(newToken());
                created.setCreatedAt(Instant.now());
                return preferences.save(created);
            });
        });
    }

    public EmailPreferencesDTO get(String username) {
        return describe(of(find(username)));
    }

    public EmailPreferencesDTO save(String username, EmailPreferencesDTO wanted) {
        UserEntity user = find(username);
        EmailPreference preference = of(user);
        choose(preference, Group.EVENT, wanted.eventUpdates(), ConsentSource.SETTINGS);
        choose(preference, Group.SUMMARY, wanted.weeklySummary(), ConsentSource.SETTINGS);
        choose(preference, Group.ACHIEVEMENTS, wanted.achievements(), ConsentSource.SETTINGS);
        choose(preference, Group.SQUAD, wanted.squad(), ConsentSource.SETTINGS);
        if (wanted.reminderTime() != null) preference.setReminderTime(wanted.reminderTime());
        if (wanted.reminderFrequency() != null) preference.setReminderFrequency(wanted.reminderFrequency());
        if (wanted.timezone() != null) preference.setTimezone(zone(wanted.timezone()).getId());
        if (wanted.reminderHabits() != null) {
            Set<UUID> own = habits.findAllByUser(user).stream().map(Habit::getHabitId).collect(Collectors.toSet());
            if (!own.containsAll(wanted.reminderHabits())) throw ApiException.notFound("Habit not found");
            preference.getReminderHabits().clear();
            preference.getReminderHabits().addAll(wanted.reminderHabits());
        }
        choose(preference, Group.REMINDERS, wanted.reminders(), ConsentSource.SETTINGS);
        if (preference.isReminders()) checkReminder(preference);
        return describe(preference);
    }

    private void checkReminder(EmailPreference preference) {
        LocalTime time = preference.getReminderTime();
        if (time.isBefore(EARLIEST) || time.isAfter(LATEST)) throw ApiException.badRequest("Pick a time between 5 AM and 10 PM");
        if (preference.getTimezone() == null) throw ApiException.badRequest("Pick a time zone");
        if (isQuiet(preference, LocalDate.now(zone(preference.getTimezone())).atTime(time).atZone(zone(preference.getTimezone())))) {
            throw ApiException.badRequest("That's within your quiet hours. Pick another time, or change your quiet hours first");
        }
    }

    /** Their quiet hours count for emails, too. */
    @Transactional(readOnly = true)
    public boolean isQuiet(EmailPreference preference, ZonedDateTime at) {
        NotificationPreference quiet = notifications.findByUserUsername(preference.getUser().getUsername()).orElse(null);
        if (quiet == null || quiet.getQuietFrom() == null || quiet.getQuietTo() == null) return false;
        return quiet.isQuiet(at.withZoneSameLocal(quiet.zone()).toInstant()); // the same clock time, wherever it is
    }

    /** Where they were last seen, for emails that should arrive in the morning. */
    @Transactional(readOnly = true)
    public ZoneId zoneOf(UserEntity user) {
        return notifications.findByUserUsername(user.getUsername()).map(NotificationPreference::zone).orElse(ZoneOffset.UTC);
    }

    /**
     * Agreeing is for one account. Stopping the commercial kinds is for the address: if it has more than one account, nobody
     * should have to find out which of them still writes.
     *
     * @param wanted null leaves it as it is
     */
    void choose(EmailPreference preference, Group group, Boolean wanted, ConsentSource source) {
        if (wanted == null) return;
        if (wanted) {
            if (preference.allows(group)) return;
            // Asking for this consent without saying where we can be reached by post isn't allowed either.
            if (group.isCommercial() && !settings.canSendCommercial()) throw ApiException.conflict("These emails aren't available yet");
            preference.choose(group, true);
            record(preference.getUser(), group, source == ConsentSource.SIGN_UP || source == ConsentSource.GOOGLE_SIGN_UP ? SIGN_UP_WORDING : WORDING.get(group), source);
            return;
        }
        String email = preference.getUser().getEmail();
        List<EmailPreference> all = email == null || !group.isCommercial() ? List.of(preference) : preferences.findAllByAddress(email);
        for (EmailPreference one : all) {
            if (!one.allows(group)) continue;
            one.choose(group, false);
            Instant now = Instant.now();
            consents.findAllByUserIdAndTypeAndGivenTrueAndWithdrawnAtIsNull(one.getUser().getId(), group).forEach(given -> given.setWithdrawnAt(now));
            record(one.getUser(), group, null, source);
        }
    }

    /** They ticked the box while signing up. It is only shown when these emails can be sent. */
    public void agreedAtSignUp(UserEntity user, ConsentSource source) {
        if (!settings.canSendCommercial()) return;
        EmailPreference preference = of(user);
        choose(preference, Group.ACHIEVEMENTS, true, source);
        choose(preference, Group.SQUAD, true, source);
    }

    /** @param wording what they agreed to, or null when they stopped it */
    private void record(UserEntity user, Group group, String wording, ConsentSource source) {
        EmailConsent consent = new EmailConsent();
        consent.setUserId(user.getId());
        consent.setEmail(user.getEmail() == null ? "" : user.getEmail());
        consent.setType(group);
        consent.setGiven(wording != null);
        consent.setSource(source);
        consent.setWording(wording);
        consent.setCreatedAt(Instant.now());
        consents.save(consent);
    }

    /* ---------- From a link in an email ---------- */

    public EmailLinkDTO open(String token, UUID from) {
        EmailPreference preference = byToken(token);
        return describeLink(preference, message(preference, from).map(message -> message.getKind().group()).orElse(null));
    }

    public EmailLinkDTO save(String token, UUID from, EmailLinkDTO wanted) {
        EmailPreference preference = byToken(token);
        Map<Group, Boolean> choices = new EnumMap<>(Group.class);
        choices.put(Group.EVENT, wanted.eventUpdates());
        choices.put(Group.SUMMARY, wanted.weeklySummary());
        choices.put(Group.ACHIEVEMENTS, wanted.achievements());
        choices.put(Group.SQUAD, wanted.squad());
        // Times and habits are only asked inside the app.
        choices.put(Group.REMINDERS, Boolean.FALSE.equals(wanted.reminders()) ? false : null);
        choices.forEach((group, on) -> {
            if (Boolean.FALSE.equals(on)) markUnsubscribed(preference, from, group);
            choose(preference, group, on, ConsentSource.EMAIL_LINK);
        });
        if (Boolean.TRUE.equals(wanted.notMine())) {
            stopEverything(preference, ConsentSource.EMAIL_LINK);
            suppress(preference.getUser().getEmail(), EmailSuppression.Reason.NOT_THEIRS);
        }
        return open(token, from);
    }

    /** The mail program's own button. It stops what that email was part of. When we can't tell, it stops everything they can choose. */
    public void unsubscribe(String token, UUID from) {
        EmailPreference preference = byToken(token);
        Group about = message(preference, from).map(message -> message.getKind().group()).filter(Group::isOptional).orElse(null);
        if (about == null) {
            stopEverything(preference, ConsentSource.ONE_CLICK);
            return;
        }
        markUnsubscribed(preference, from, about);
        choose(preference, about, false, ConsentSource.ONE_CLICK);
    }

    private void markUnsubscribed(EmailPreference preference, UUID from, Group group) {
        message(preference, from).filter(message -> message.getKind().group() == group && message.getUnsubscribedAt() == null)
                .ifPresent(message -> message.setUnsubscribedAt(Instant.now()));
    }

    /** One of theirs, or nothing. */
    private Optional<EmailMessage> message(EmailPreference preference, UUID id) {
        return id == null ? Optional.empty() : messages.findForUpdate(id).filter(message -> message.getUserId().equals(preference.getUser().getId()));
    }

    /* ---------- Addresses nothing goes to ---------- */

    @Transactional(readOnly = true)
    public boolean isSuppressed(String email) {
        return suppressions.existsById(email.toLowerCase(Locale.ROOT));
    }

    /**
     * Whoever reported us as spam can still get back into their account. After a bounce nothing arrives anyway, and someone who
     * never signed up has no account to get into.
     */
    @Transactional(readOnly = true)
    public boolean isSuppressed(String email, EmailKind kind) {
        return suppressions.findById(email.toLowerCase(Locale.ROOT))
                .map(found -> !(kind.isEssential() && found.getReason() == EmailSuppression.Reason.COMPLAINED)).orElse(false);
    }

    public void suppress(String email, EmailSuppression.Reason reason) {
        if (email == null) return;
        // A complaint must not hide that the address doesn't work, or isn't theirs.
        EmailSuppression suppression = suppressions.findById(email.toLowerCase(Locale.ROOT)).orElseGet(EmailSuppression::new);
        if (suppression.getEmail() != null && (reason == EmailSuppression.Reason.COMPLAINED || suppression.getReason() == reason)) return;
        suppression.setEmail(email.toLowerCase(Locale.ROOT));
        suppression.setReason(reason);
        suppression.setCreatedAt(Instant.now());
        suppressions.save(suppression);
    }

    /** Someone reported us as spam. */
    public void complained(UUID userId, String email) {
        preferences.findByUserId(userId).ifPresent(preference -> stopEverything(preference, ConsentSource.COMPLAINT));
        suppress(email, EmailSuppression.Reason.COMPLAINED);
    }

    private void stopEverything(EmailPreference preference, ConsentSource source) {
        for (Group group : Group.values()) if (group.isOptional()) choose(preference, group, false, source);
    }

    /* ---------- */

    private UserEntity find(String username) {
        UserEntity user = users.findByUsername(username);
        if (user == null) throw ApiException.notFound("User not found");
        return user;
    }

    private EmailPreference byToken(String token) {
        return preferences.findByToken(token).orElseThrow(() -> ApiException.notFound("This link doesn't work any more"));
    }

    private EmailPreferencesDTO describe(EmailPreference p) {
        String email = p.getUser().getEmail();
        return new EmailPreferencesDTO(email, settings.isReady(), email == null || isSuppressed(email), p.getUser().getEmailVerifiedAt() != null,
                settings.canSendCommercial(), p.isEventUpdates(), p.isWeeklySummary(), p.isReminders(), p.isAchievements(), p.isSquad(),
                p.getReminderTime(), p.getTimezone(), p.getReminderFrequency(), Set.copyOf(p.getReminderHabits()));
    }

    private EmailLinkDTO describeLink(EmailPreference p, EmailKind.Group about) {
        String email = p.getUser().getEmail();
        return new EmailLinkDTO(hidden(email), about, email == null || isSuppressed(email), settings.canSendCommercial(), p.isEventUpdates(),
                p.isWeeklySummary(), p.isReminders(), p.isAchievements(), p.isSquad(), null);
    }

    static String hidden(String email) {
        int at = email == null ? -1 : email.lastIndexOf('@');
        return at < 1 ? "" : email.charAt(0) + "***" + email.substring(at);
    }

    private static ZoneId zone(String id) {
        try {
            return ZoneId.of(id);
        } catch (DateTimeException e) {
            throw ApiException.badRequest("Unknown time zone");
        }
    }

    static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
