package com.johnson.habit.service;

import com.johnson.habit.dto.habit.DayDTO.State;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.enums.Achievement;

import java.time.LocalDate;
import java.util.*;

/**
 * Works out from someone's records which achievements they have reached, and on which day. The same records always give
 * the same answer. Small versions count as showing up; only full sessions count as sessions.
 */
public final class Achievements {
    static final int RHYTHM_DAYS = 3;
    static final int FULL_WEEK_SESSIONS = 3;
    static final int SESSIONS = 10;
    static final int MORE_SESSIONS = 25;

    private final SortedSet<LocalDate> daysShownUp = new TreeSet<>();
    private final List<LocalDate> fullSessions = new ArrayList<>();
    private final Map<Achievement, LocalDate> earned = new EnumMap<>(Achievement.class);

    public Achievements(List<Habit> habits, LocalDate today) {
        for (Habit habit : habits) read(new HabitCalendar(habit, today), today);
        Collections.sort(fullSessions);
        List<LocalDate> days = List.copyOf(daysShownUp);
        reached(Achievement.FIRST_STEP, days, 1);
        reached(Achievement.FINDING_YOUR_RHYTHM, days, RHYTHM_DAYS);
        reached(Achievement.SHOWING_UP, fullSessions, SESSIONS);
        reached(Achievement.CONSISTENCY_BUILDER, fullSessions, MORE_SESSIONS);
    }

    public Map<Achievement, LocalDate> earned() {
        return earned;
    }

    /** {done, goal}, or null for achievements that don't count anything. */
    public int[] progress(Achievement achievement) {
        return switch (achievement) {
            case FINDING_YOUR_RHYTHM -> progress(daysShownUp.size(), RHYTHM_DAYS);
            case SHOWING_UP -> progress(fullSessions.size(), SESSIONS);
            case CONSISTENCY_BUILDER -> progress(fullSessions.size(), MORE_SESSIONS);
            default -> null;
        };
    }

    private static int[] progress(int done, int goal) {
        return new int[]{Math.min(done, goal), goal};
    }

    private void read(HabitCalendar calendar, LocalDate today) {
        boolean missed = false;
        int planned = 0; // this week so far
        int done = 0;
        LocalDate lastDone = null;
        LocalDate end = HabitCalendar.weekStart(today).plusDays(6);
        for (LocalDate date = calendar.start(); !date.isAfter(end); date = date.plusDays(1)) {
            State state = calendar.state(date);
            if (calendar.isPlanned(date)) planned++;
            if (!date.isAfter(today)) {
                if (state == State.COMPLETED) fullSessions.add(date);
                if (state == State.COMPLETED || state == State.MINIMUM) {
                    daysShownUp.add(date);
                    done++;
                    lastDone = date;
                    if (missed) earliest(Achievement.BACK_ON_TRACK, date);
                }
                // Coming back needs something to come back to, so a late first session isn't one.
                if (lastDone != null && (state == State.SKIPPED || state == State.NO_RECORD)) missed = true;
            }
            if (HabitCalendar.weekStart(date.plusDays(1)).isAfter(date)) { // Sunday
                if (done == planned && done >= FULL_WEEK_SESSIONS) earliest(Achievement.FULL_WEEK, lastDone);
                planned = 0;
                done = 0;
            }
        }
    }

    private void earliest(Achievement achievement, LocalDate date) {
        earned.merge(achievement, date, (a, b) -> a.isBefore(b) ? a : b);
    }

    private void reached(Achievement achievement, List<LocalDate> dates, int count) {
        if (dates.size() >= count) earned.put(achievement, dates.get(count - 1));
    }
}
