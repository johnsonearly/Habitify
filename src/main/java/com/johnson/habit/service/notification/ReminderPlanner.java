package com.johnson.habit.service.notification;

import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.NotificationPreference;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.NotificationType;
import com.johnson.habit.repository.*;
import com.johnson.habit.service.HabitCalendar;
import com.johnson.habit.service.WeeklyReviewService;
import com.johnson.habit.service.notification.NotificationService.Message;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Works out what one person is due at a given moment, in their own time zone. Running it again a minute
 * later, or on two servers at once, creates nothing new: every message has a key the database allows once.
 */
@Service
@RequiredArgsConstructor
public class ReminderPlanner {
    /** After downtime, a reminder this long past the planned time is no longer useful. */
    private static final Duration LATEST_REMINDER = Duration.ofMinutes(30);
    private static final LocalTime FOLLOW_UP_FROM = LocalTime.of(9, 0);
    /** At most one follow-up a week, whatever was missed. */
    private static final Duration FOLLOW_UP_GAP = Duration.ofDays(7);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

    private final NotificationPreferenceRepository preferences;
    private final NotificationRepository notifications;
    private final HabitRepository habits;
    private final WeeklyReviewService reviews;
    private final NotificationService notificationService;

    @Transactional
    public void run(UUID preferenceId, Instant now) {
        NotificationPreference preference = preferences.findById(preferenceId).orElse(null);
        if (preference == null) return;
        UserEntity user = preference.getUser();
        List<Habit> active = habits.findAllByUser(user).stream().filter(Habit::isActive).toList();
        ZonedDateTime local = now.atZone(preference.zone());

        if (preference.isHabitReminders()) active.forEach(habit -> remind(user, habit, local));
        // These two can wait for the end of quiet hours; a reminder can't.
        if (preference.isQuiet(now)) return;
        if (preference.isMissedSessions()) followUp(user, active, local);
        if (preference.isWeeklyReview()) reviewReady(user, active, preference, local);
    }

    private void remind(UserEntity user, Habit habit, ZonedDateTime now) {
        if (habit.getPlannedAt() == null || habit.getReminderMinutesBefore() == null) return;
        // Tomorrow too: 30 minutes before 00:10 is still today.
        for (LocalDate date : List.of(now.toLocalDate(), now.toLocalDate().plusDays(1))) {
            // atZone moves times that don't exist on a clock change forward, and picks one of a repeated hour.
            ZonedDateTime planned = date.atTime(habit.getPlannedAt()).atZone(now.getZone());
            ZonedDateTime due = planned.minusMinutes(habit.getReminderMinutesBefore());
            if (now.isBefore(due) || now.isAfter(planned.plus(LATEST_REMINDER))) continue;
            if (!new HabitCalendar(habit, now.toLocalDate()).isOpen(date)) continue;
            String body = habit.getMinimumAction() == null
                    ? "Ready when you are."
                    : "Ready when you are. Difficult day? The small version: " + habit.getMinimumAction() + ".";
            notificationService.notify(user, new Message(NotificationType.HABIT_REMINDER,
                    "reminder:" + habit.getHabitId() + ":" + date,
                    habit.getTitle() + " is planned for " + clock(habit.getPlannedAt()), body, "/dashboard", habit.getHabitId()), now.toInstant());
        }
    }

    private void followUp(UserEntity user, List<Habit> active, ZonedDateTime now) {
        if (now.toLocalTime().isBefore(FOLLOW_UP_FROM)) return;
        LocalDate today = now.toLocalDate();
        LocalDate yesterday = today.minusDays(1);
        List<Habit> missed = active.stream().filter(h -> yesterday.equals(new HabitCalendar(h, today).missed())).toList();
        if (missed.isEmpty()) return;
        if (notifications.existsByUserIdAndTypeAndCreatedAtAfter(user.getId(), NotificationType.MISSED_SESSION,
                now.toInstant().minus(FOLLOW_UP_GAP))) return;
        boolean one = missed.size() == 1;
        String title = one ? "No check-in for " + missed.getFirst().getTitle() + " yesterday" : "A few things didn't happen yesterday";
        notificationService.notify(user, new Message(NotificationType.MISSED_SESSION, "missed:" + yesterday, title,
                "That's fine. You can move it, change the plan or just carry on.", "/dashboard",
                one ? missed.getFirst().getHabitId() : null), now.toInstant());
    }

    private void reviewReady(UserEntity user, List<Habit> active, NotificationPreference preference, ZonedDateTime now) {
        LocalDate today = now.toLocalDate();
        if (today.getDayOfWeek() != preference.getReviewDay() || now.toLocalTime().isBefore(preference.getReviewTime())) return;
        LocalDate week = WeeklyReviewService.reviewWeek(today);
        boolean anythingPlanned = active.stream()
                .anyMatch(h -> new HabitCalendar(h, today).count(week, week.plusDays(6)).getPlanned() > 0);
        if (!anythingPlanned || reviews.isReviewed(user.getUsername(), week)) return;
        notificationService.notify(user, new Message(NotificationType.WEEKLY_REVIEW, "review:" + week,
                "Your weekly review is ready", "Take a look at what went well and what to try next.",
                "/review", null), now.toInstant());
    }

    /** "7 PM" or "7:30 PM" */
    static String clock(LocalTime time) {
        return CLOCK.format(time).replace(":00", "");
    }
}
