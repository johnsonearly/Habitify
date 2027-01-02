package com.johnson.habit.service;

import com.johnson.habit.dto.habit.DayDTO.State;
import com.johnson.habit.dto.reward.ChallengeDTO;
import com.johnson.habit.entity.Habit;

import java.time.LocalDate;
import java.util.*;

/**
 * One personal challenge a week, Monday to Sunday: do most of what you planned. It follows the plan, so it never asks
 * for a day that isn't planned, and rest days, breaks and the time before a habit started don't count.
 */
public final class WeeklyChallenge {
    /** One session a week isn't a challenge, it's the habit. */
    static final int MIN_PLANNED = 2;

    private WeeklyChallenge() {
    }

    /** Null when too little is planned this week. {@code completed} only looks at the numbers. */
    public static ChallengeDTO find(List<Habit> habits, LocalDate today) {
        LocalDate week = HabitCalendar.weekStart(today);
        LocalDate end = week.plusDays(6);
        Map<Habit, HabitCalendar> calendars = new IdentityHashMap<>();
        LocalDate began = end;
        for (Habit habit : habits) {
            HabitCalendar calendar = new HabitCalendar(habit, today);
            if (week.datesUntil(end.plusDays(1)).noneMatch(calendar::isPlanned)) continue;
            calendars.put(habit, calendar);
            if (calendar.start().isBefore(began)) began = calendar.start();
        }
        if (began.isBefore(week)) began = week;

        int planned = 0;
        int done = 0;
        int remaining = 0;
        for (HabitCalendar calendar : calendars.values()) {
            // A habit added later in the week can help, but doesn't raise the bar for the days that are left.
            boolean fromTheStart = !calendar.start().isAfter(began);
            for (LocalDate date = week; !date.isAfter(end); date = date.plusDays(1)) {
                State state = calendar.state(date);
                if (!date.isAfter(today) && (state == State.COMPLETED || state == State.MINIMUM)) done++;
                if (fromTheStart && calendar.isPlanned(date)) planned++;
                if (!date.isBefore(today) && calendar.isOpen(date)) remaining++;
            }
        }
        if (planned < MIN_PLANNED) return null;
        int target = target(planned);
        String title = calendars.size() == 1 ? calendars.keySet().iterator().next().getTitle() : null;
        return new ChallengeDTO(week, end, title, target, planned, done, remaining, done >= target);
    }

    /** About 80%, rounded down: 2 of 3, 4 of 5, 5 of 7. */
    static int target(int planned) {
        return Math.max(MIN_PLANNED, planned * 4 / 5);
    }
}
