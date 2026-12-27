package com.johnson.habit.service;

import com.johnson.habit.dto.habit.DayDTO;
import com.johnson.habit.dto.habit.InsightDTO;
import com.johnson.habit.dto.habit.ProgressCountDTO;
import com.johnson.habit.entity.CheckIn;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.enums.MissReason;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Plain counting rules that turn records into short observations. Each rule has a minimum number of
 * observations, so one missed session never becomes "a pattern". See the constants for the limits.
 */
public final class Insights {
    static final int WINDOW_DAYS = 42;
    static final int MIN_PLANNED = 8;
    static final int MIN_PER_WEEKDAY = 3;
    static final double WEEKDAY_GAP = 0.5;
    static final int MIN_SAME_REASON = 3;
    static final int MIN_SMALL_VERSIONS = 3;
    static final double STEADY = 0.8;

    private Insights() {
    }

    /** Most useful first: things that suggest a change, then what's going well. */
    public static List<InsightDTO> find(List<Habit> habits, LocalDate today) {
        List<InsightDTO> changes = new ArrayList<>();
        List<InsightDTO> steady = new ArrayList<>();
        for (Habit habit : habits) {
            HabitCalendar calendar = new HabitCalendar(habit, today);
            if (!habit.isActive() || calendar.isPaused(today)) continue;
            InsightDTO change = weekdays(habit, calendar, today);
            if (change == null) change = sameReason(habit, today);
            if (change == null) change = mostlySmall(habit, calendar, today);
            if (change != null) {
                changes.add(change);
                continue;
            }
            ProgressCountDTO count = calendar.count(today.minusDays(WINDOW_DAYS), today);
            if (count.getPlanned() >= MIN_PLANNED && rate(count.getCompleted(), count.getPlanned()) >= STEADY) {
                steady.add(new InsightDTO(InsightDTO.Kind.FACT, "You've done %s %d of the %d times you planned it over the last six weeks."
                        .formatted(quoted(habit), count.getCompleted(), count.getPlanned()),
                        "This plan seems to fit. No need to change it.", habit.getHabitId(), null));
            }
        }
        changes.addAll(steady);
        return changes;
    }

    /** One weekday going much better than another. */
    private static InsightDTO weekdays(Habit habit, HabitCalendar calendar, LocalDate today) {
        Map<DayOfWeek, int[]> byDay = new EnumMap<>(DayOfWeek.class); // {done, planned}
        int planned = 0;
        for (LocalDate date = today.minusDays(WINDOW_DAYS); date.isBefore(today); date = date.plusDays(1)) {
            if (date.isBefore(calendar.start()) || !calendar.isPlanned(date)) continue;
            int[] count = byDay.computeIfAbsent(date.getDayOfWeek(), day -> new int[2]);
            count[1]++;
            planned++;
            DayDTO.State state = calendar.state(date);
            if (state == DayDTO.State.COMPLETED || state == DayDTO.State.MINIMUM) count[0]++;
        }
        if (planned < MIN_PLANNED) return null;

        // Only days still in the plan: there's nothing to suggest about one the user already dropped.
        Set<DayOfWeek> current = calendar.daysOn(today);
        List<Map.Entry<DayOfWeek, int[]>> days = byDay.entrySet().stream()
                .filter(e -> e.getValue()[1] >= MIN_PER_WEEKDAY && current.contains(e.getKey()))
                .sorted(Comparator.comparingDouble(e -> rate(e.getValue()[0], e.getValue()[1])))
                .toList();
        if (days.size() < 2) return null;
        var worst = days.getFirst();
        var best = days.getLast();
        if (rate(best.getValue()[0], best.getValue()[1]) - rate(worst.getValue()[0], worst.getValue()[1]) < WEEKDAY_GAP) return null;
        return new InsightDTO(InsightDTO.Kind.PATTERN, "Over the last six weeks you did %s on %d of %d %ss, and %d of %d %ss."
                .formatted(quoted(habit), best.getValue()[0], best.getValue()[1], name(best.getKey()),
                        worst.getValue()[0], worst.getValue()[1], name(worst.getKey())),
                "Would a different day or time suit it better than %s?".formatted(name(worst.getKey())), habit.getHabitId(), "time");
    }

    /** The user has given the same reason several times. Reasons are theirs, so we only repeat them back. */
    private static InsightDTO sameReason(Habit habit, LocalDate today) {
        Map<MissReason, Long> reasons = habit.getCheckIns().stream()
                .filter(c -> c.getReason() != null && !c.getCheckInDate().toLocalDate().isBefore(today.minusDays(WINDOW_DAYS)))
                .collect(Collectors.groupingBy(CheckIn::getReason, () -> new EnumMap<>(MissReason.class), Collectors.counting()));
        var top = reasons.entrySet().stream()
                .filter(e -> e.getValue() >= MIN_SAME_REASON && suggestion(e.getKey()) != null)
                .max(Map.Entry.comparingByValue()).orElse(null);
        if (top == null) return null;
        String[] idea = suggestion(top.getKey());
        return new InsightDTO(InsightDTO.Kind.PATTERN, "You've said %s %d times about %s in the last six weeks."
                .formatted(idea[0], top.getValue(), quoted(habit)), idea[1], habit.getHabitId(), idea[2]);
    }

    private static String[] suggestion(MissReason reason) {
        return switch (reason) {
            case NO_TIME -> new String[]{"\"I didn't have enough time\"", "Would a shorter session fit more easily?", "duration"};
            case TIRED -> new String[]{"\"I was tired\"", "Would an earlier time of day help?", "time"};
            case TOO_DIFFICULT -> new String[]{"\"it felt too difficult\"", "What would half of it look like?", "duration"};
            case FORGOT -> new String[]{"\"I forgot\"", "Could it follow something you already do, or have a reminder?", "cue"};
            case SCHEDULE_CHANGED -> new String[]{"\"my schedule changed\"", "Do these days still suit you?", "time"};
            default -> null;
        };
    }

    private static InsightDTO mostlySmall(Habit habit, HabitCalendar calendar, LocalDate today) {
        ProgressCountDTO count = calendar.count(today.minusDays(WINDOW_DAYS), today);
        if (count.getMinimum() < MIN_SMALL_VERSIONS || count.getMinimum() <= count.getCompleted()) return null;
        return new InsightDTO(InsightDTO.Kind.PATTERN, "Over the last six weeks you did the small version of %s %d times and the full one %d times."
                .formatted(quoted(habit), count.getMinimum(), count.getCompleted()),
                "Would a shorter session make a better everyday target?", habit.getHabitId(), "duration");
    }

    static double rate(int done, int planned) {
        return planned == 0 ? 0 : (double) done / planned;
    }

    private static String quoted(Habit habit) {
        return "\"" + habit.getTitle() + "\"";
    }

    private static String name(DayOfWeek day) {
        return day.getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    }
}
