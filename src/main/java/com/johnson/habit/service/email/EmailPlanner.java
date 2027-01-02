package com.johnson.habit.service.email;

import com.johnson.habit.dto.event.LeaderboardDTO;
import com.johnson.habit.dto.habit.DayDTO;
import com.johnson.habit.dto.habit.ProgressCountDTO;
import com.johnson.habit.entity.*;
import com.johnson.habit.entity.AccountLink.Purpose;
import com.johnson.habit.entity.enums.Achievement;
import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.entity.enums.EventAchievement;
import com.johnson.habit.entity.enums.Quest;
import com.johnson.habit.repository.*;
import com.johnson.habit.service.EventLeaderboardService;
import com.johnson.habit.service.EventProgress;
import com.johnson.habit.service.HabitCalendar;
import com.johnson.habit.service.LiveEvents;
import com.johnson.habit.service.email.AutomaticEmails.Week;
import com.johnson.habit.service.email.EmailService.Draft;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Works out which email one person is due at a given moment, where they are. Running it again creates nothing new: every
 * email has a key the database allows once. About an event there is at most one a day, in the morning after something
 * happened, so a check-in that is undone again was never announced.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class EmailPlanner {
    /** After downtime, a reminder this much later is no longer useful. */
    private static final Duration LATEST_REMINDER = Duration.ofMinutes(60);
    private static final LocalTime MORNING = LocalTime.of(9, 0);
    private static final LocalTime EVENING = LocalTime.of(20, 0);
    /** From the other end of the world, a last day takes until the day after the next one to be over. Then the ranking is final. */
    private static final int RESULTS_AFTER_DAYS = 2;
    private static final int ALMOST_THERE = 2;
    private static final int ACHIEVEMENTS_WAIT_DAYS = 3;
    /** Nobody gets two of these on the same day. */
    private static final Set<EmailKind> ONE_A_DAY = EnumSet.of(EmailKind.WEEKLY_SUMMARY, EmailKind.WEEKLY_PROGRESS, EmailKind.EVENT_STARTING_SOON, EmailKind.EVENT_STARTED,
            EmailKind.EVENT_RESULTS, EmailKind.AVATAR_REWARD, EmailKind.EVENT_MILESTONE, EmailKind.EVENT_FINISH_NEAR, EmailKind.ACHIEVEMENT);

    private final EmailPreferences preferences;
    private final EmailPreferenceRepository saved;
    private final EventParticipationRepository participations;
    private final HabitRepository habits;
    private final EmailMessageRepository messages;
    private final UserRepository users;
    private final UserBadgeRepository badges;
    private final AccountLinks links;
    private final EventLeaderboardService leaderboard;
    private final LiveEvents events;
    private final EmailService emails;
    private final AutomaticEmails texts;

    /* ---------- Right after something happened ---------- */

    public void welcome(UUID userId) {
        UserEntity user = users.findById(userId).orElseThrow();
        // Once per address, so that nobody can fill a stranger's inbox by signing up over and over.
        if (user.getEmail() == null || messages.existsByKindAndToAddressIgnoreCase(EmailKind.WELCOME, user.getEmail().strip())) return;
        Instant now = Instant.now();
        emails.send(user, texts.welcome(userId, user.getEmailVerifiedAt() == null ? links.create(user, Purpose.CONFIRM_EMAIL, now) : null), now);
    }

    public boolean confirmation(UserEntity user, Instant now) {
        return emails.send(user, texts.confirmation(links.create(user, Purpose.CONFIRM_EMAIL, now)), now);
    }

    /** Someone who only ever used Google has no password to replace, so they hear how to get in instead. */
    public void passwordReset(UserEntity user, Instant now) {
        emails.send(user, user.getPassword() == null ? texts.useGoogle() : texts.passwordReset(user.getUsername(), links.create(user, Purpose.RESET_PASSWORD, now)), now);
    }

    public void changed(UUID userId, AccountChanged.What what) {
        emails.send(users.findById(userId).orElseThrow(), texts.changed(what), Instant.now());
    }

    /** In the morning, so that a check-in someone takes back again was never announced. */
    public void squadGoal(UUID userId, SquadGoalReached goal, Instant now) {
        UserEntity user = users.findById(userId).orElseThrow();
        ZoneId zone = preferences.zoneOf(user);
        Instant morning = now.atZone(zone).toLocalDate().plusDays(1).atTime(MORNING).atZone(zone).toInstant();
        emails.send(user, texts.squadGoal(squadKey(goal.groupId(), goal.week()) + userId, goal.squad(), goal.sessions()), now, morning);
    }

    public void squadGoalUndone(SquadGoalUndone goal) {
        messages.withdraw(squadKey(goal.groupId(), goal.week()));
    }

    private static String squadKey(UUID groupId, LocalDate week) {
        return "squad-goal:" + groupId + ":" + week + ":";
    }

    public void joined(UUID userId, String eventId, LocalDate today) {
        EventParticipation participation = participations.findByUserIdAndEventId(userId, eventId).filter(p -> p.getLeftOn() == null).orElse(null);
        LiveEvents.Definition event = events.find(eventId).orElse(null);
        if (participation == null || event == null) return;
        emails.send(participation.getUser(), texts.joined(userId, eventId, event, participation.getLane(), participation.getTarget(), today), Instant.now());
    }

    /* ---------- Every minute ---------- */

    /** For someone who asked for reminders, at the time they picked. Nothing when there is nothing left to do today. */
    public void remind(UUID userId, Instant now) {
        EmailPreference preference = saved.findByUserId(userId).orElse(null);
        if (preference == null || !preference.isReminders() || preference.getTimezone() == null) return;
        ZonedDateTime local = now.atZone(ZoneId.of(preference.getTimezone()));
        LocalDate today = local.toLocalDate();
        ZonedDateTime due = today.atTime(preference.getReminderTime()).atZone(local.getZone());
        if (local.isBefore(due) || local.isAfter(due.plus(LATEST_REMINDER))) return;
        if (!preference.getReminderFrequency().covers(today.getDayOfWeek()) || preferences.isQuiet(preference, local)) return;
        Set<UUID> chosen = preference.getReminderHabits();
        List<Habit> open = habits.findAllByUser(preference.getUser()).stream().filter(Habit::isActive)
                .filter(habit -> chosen.isEmpty() || chosen.contains(habit.getHabitId()))
                .filter(habit -> new HabitCalendar(habit, today).isOpen(today)).toList();
        if (!open.isEmpty()) emails.send(preference.getUser(), texts.reminder(userId, today, open), now);
    }

    /* ---------- Once a day ---------- */

    public void event(UUID userId, String eventId, Instant now) {
        LiveEvents.Definition event = events.find(eventId).orElse(null);
        EventParticipation participation = participations.findByUserIdAndEventId(userId, eventId).filter(p -> p.getLeftOn() == null).orElse(null);
        if (event == null || participation == null) return;
        UserEntity user = participation.getUser();
        EmailPreference preference = preferences.of(user);
        LocalDate today = daytime(preference, now);
        if (today == null) return;

        int week = (int) ChronoUnit.DAYS.between(event.getStartsOn(), today) / 7;
        boolean weekEnded = week >= 1 && today.equals(event.getStartsOn().plusDays(week * 7L)) && !today.isAfter(event.endsOn().plusDays(1))
                && participation.getJoinedOn().isBefore(today);
        if (weekEnded && preference.isWeeklySummary()) {
            emails.send(user, week(participation, event, week, today), now);
            return; // it says the rest, too
        }
        Draft news = news(participation, event, today);
        if (news != null) emails.send(user, news, now);
    }

    /** Which day it is for them, or null when it isn't a good time to write. */
    private LocalDate daytime(EmailPreference preference, Instant now) {
        ZonedDateTime local = now.atZone(preferences.zoneOf(preference.getUser()));
        boolean awake = !local.toLocalTime().isBefore(MORNING) && !local.toLocalTime().isAfter(EVENING) && !preferences.isQuiet(preference, local);
        return awake ? local.toLocalDate() : null;
    }

    /** What isn't about an event: their week on Mondays, and achievements the morning after. */
    public void daily(UUID userId, Instant now) {
        EmailPreference preference = saved.findByUserId(userId).orElse(null);
        LocalDate today = preference == null ? null : daytime(preference, now);
        if (today == null) return;
        UserEntity user = preference.getUser();
        // An event has a weekly summary of its own.
        if (preference.isWeeklySummary() && today.getDayOfWeek() == DayOfWeek.MONDAY && !isInEvent(user, today)) weekly(user, today, now);
        if (preference.isAchievements()) achievements(user, today, now);
    }

    private boolean isInEvent(UserEntity user, LocalDate today) {
        return participations.findAllByUserUsername(user.getUsername()).stream().filter(participation -> participation.getLeftOn() == null)
                .map(participation -> events.find(participation.getEventId()).orElse(null)).filter(Objects::nonNull)
                .anyMatch(event -> !today.isBefore(event.getStartsOn()) && !today.isAfter(event.endsOn().plusDays(1)));
    }

    private void weekly(UserEntity user, LocalDate monday, Instant now) {
        LocalDate first = monday.minusWeeks(1);
        ProgressCountDTO count = new ProgressCountDTO();
        Set<LocalDate> days = new HashSet<>();
        int ahead = 0;
        for (Habit habit : habits.findAllByUser(user)) {
            HabitCalendar calendar = new HabitCalendar(habit, monday);
            count = count.plus(calendar.count(first, monday.minusDays(1)));
            calendar.days(first, monday.minusDays(1)).stream().filter(day -> day.getState() == DayDTO.State.COMPLETED || day.getState() == DayDTO.State.MINIMUM)
                    .forEach(day -> days.add(day.getDate()));
            if (habit.isActive()) ahead += (int) monday.datesUntil(monday.plusDays(7)).filter(calendar::isPlanned).count();
        }
        int sessions = count.getCompleted() + count.getMinimum();
        if (count.getPlanned() == 0 && sessions == 0) return;
        emails.send(user, texts.weeklyProgress("weekly-progress:" + first + ":" + user.getId(), sessions, count.getPlanned(), days.size(), ahead), now);
    }

    /** One email for everything earned on one day, and only on a day without another one. What had to wait comes a day later. */
    private void achievements(UserEntity user, LocalDate today, Instant now) {
        Map<LocalDate, List<Achievement>> earned = badges.findAllByUserUsername(user.getUsername()).stream()
                .filter(badge -> within(badge.getEarnedOn(), today.minusDays(ACHIEVEMENTS_WAIT_DAYS), today.minusDays(1)))
                .collect(Collectors.groupingBy(UserBadge::getEarnedOn, TreeMap::new, Collectors.mapping(UserBadge::getAchievement, Collectors.toList())));
        for (Map.Entry<LocalDate, List<Achievement>> day : earned.entrySet()) {
            String key = "achievements:" + day.getKey() + ":" + user.getId();
            if (messages.existsByDedupeKey(key)) continue;
            Instant midnight = today.atStartOfDay(preferences.zoneOf(user)).toInstant();
            if (!messages.existsByUserIdAndKindInAndCreatedAtAfter(user.getId(), ONE_A_DAY, midnight)) emails.send(user, texts.achievements(key, day.getValue()), now);
            return;
        }
    }

    private Draft news(EventParticipation participation, LiveEvents.Definition event, LocalDate today) {
        String id = participation.getEventId();
        String key = "event-day:" + id + ":" + today + ":" + participation.getUser().getId();
        LocalDate start = event.getStartsOn();
        if (today.isBefore(start)) {
            return today.equals(start.minusDays(1)) && participation.getJoinedOn().isBefore(today) ? texts.startingSoon(key, id, event) : null;
        }
        if (today.equals(start)) return participation.getJoinedOn().isBefore(today) ? texts.started(key, id, event) : null;

        EventProgress progress = new EventProgress(participation, event);
        int done = (int) progress.days().stream().filter(day -> day.isBefore(today)).count();
        if (today.isAfter(event.endsOn().plusDays(1))) {
            if (!today.equals(event.endsOn().plusDays(RESULTS_AFTER_DAYS))) return null;
            return texts.results(key, id, event, done, progress.stageAfter(done), participation.getLane(), rank(participation, today), participation.getCompletedOn() != null,
                    progress.achievements().keySet().stream().map(EventAchievement::getTitle).toList());
        }

        LocalDate yesterday = today.minusDays(1);
        if (!progress.days().contains(yesterday)) return null;
        int stage = progress.stageAfter(done);
        if (yesterday.equals(participation.getCompletedOn())) return texts.finished(key, id, event, done);
        if (stage > progress.stageAfter(done - 1)) return texts.evolved(key, id, stage, toNext(progress, stage, done));
        if (participation.getQuests().stream().anyMatch(quest -> quest.getQuest() == Quest.HALFWAY && quest.getEarnedOn().equals(yesterday))) {
            return texts.halfway(key, id, done, participation.getTarget());
        }
        int left = participation.getTarget() - done;
        return left == ALMOST_THERE && !today.isAfter(event.endsOn()) ? texts.almostThere(key, id, event, left) : null;
    }

    private Draft week(EventParticipation participation, LiveEvents.Definition event, int number, LocalDate today) {
        LocalDate first = event.getStartsOn().plusDays((number - 1) * 7L);
        LocalDate last = first.plusDays(6);
        ProgressCountDTO count = new ProgressCountDTO();
        for (Habit habit : habits.findAllById(participation.getHabits().stream().map(EventHabit::getHabitId).toList())) {
            LocalDate from = participation.getJoinedOn().isAfter(first) ? participation.getJoinedOn() : first;
            count = count.plus(new HabitCalendar(habit, today).count(from, last));
        }
        EventProgress progress = new EventProgress(participation, event);
        int done = (int) progress.days().stream().filter(day -> day.isBefore(today)).count();
        int sessions = count.getCompleted() + count.getMinimum();
        int stage = progress.stageAfter(done);
        Week week = new Week(number, stage, (int) progress.days().stream().filter(day -> within(day, first, last)).count(), sessions, count.getPlanned(),
                count.getPlanned() == 0 ? null : Math.round(100f * sessions / count.getPlanned()),
                (int) participation.getQuests().stream().filter(quest -> within(quest.getEarnedOn(), first, last)).count(),
                rank(participation, today), toNext(progress, stage, done), done, participation.getTarget(),
                progress.achievements().entrySet().stream().filter(got -> within(got.getValue(), first, last)).map(got -> got.getKey().getTitle()).toList());
        return texts.weekly("weekly:" + participation.getEventId() + ":" + number + ":" + participation.getUser().getId(),
                participation.getEventId(), event, participation.getLane(), week);
    }

    private Integer rank(EventParticipation participation, LocalDate today) {
        LeaderboardDTO.Me me = leaderboard.lane(participation.getUser().getUsername(), participation.getEventId(), null, 0, 1, today).me();
        return me == null ? null : me.rank();
    }

    private static Integer toNext(EventProgress progress, int stage, int done) {
        return stage == EventProgress.STAGES ? null : progress.stageGoals().get(stage) - done;
    }

    private static boolean within(LocalDate day, LocalDate first, LocalDate last) {
        return !day.isBefore(first) && !day.isAfter(last);
    }
}
