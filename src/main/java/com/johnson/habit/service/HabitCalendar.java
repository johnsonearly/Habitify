package com.johnson.habit.service;

import com.johnson.habit.entity.HabitPause;
import com.johnson.habit.dto.habit.DayDTO;
import com.johnson.habit.dto.habit.ProgressCountDTO;
import com.johnson.habit.dto.habit.WeekDTO;
import com.johnson.habit.entity.CheckIn;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.HabitSchedule;
import com.johnson.habit.entity.enums.CheckInStatus;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.stream.Stream;

/**
 * The one place that decides which days a habit was planned for and what happened on them.
 * Streaks, completion counts, "next" and "missed" all come from here, so they can't disagree.
 * "Today" is the user's date, passed in by the caller.
 */
public final class HabitCalendar {
    /** How far back a missed day can still be explained or moved, and how far ahead it can be moved. */
    public static final int RECOVERY_DAYS = 7;
    private static final Set<DayOfWeek> EVERY_DAY = EnumSet.allOf(DayOfWeek.class);

    private final LocalDate today;
    private final LocalDate start;
    private final LocalDate endedOn;
    private final NavigableMap<LocalDate, Set<DayOfWeek>> schedule = new TreeMap<>();
    private final NavigableMap<LocalDate, CheckIn> records = new TreeMap<>();
    private final Set<LocalDate> movedTo = new HashSet<>();
    private final List<HabitPause> pauses;

    public HabitCalendar(Habit habit, LocalDate today) {
        this.today = today;
        this.endedOn = habit.getEndedOn();
        this.pauses = habit.getPauses();
        for (HabitSchedule version : habit.getSchedules()) {
            schedule.put(version.getEffectiveFrom(), version.getDays());
        }
        for (CheckIn checkIn : habit.getCheckIns()) {
            records.merge(checkIn.getCheckInDate().toLocalDate(), checkIn,
                    (a, b) -> a.getStatus() == CheckInStatus.COMPLETED ? a : b);
        }
        for (CheckIn checkIn : records.values()) {
            if (checkIn.getStatus() == CheckInStatus.RESCHEDULED) movedTo.add(checkIn.getRescheduledTo());
        }
        this.start = findStart(habit);
    }

    /** Older habits have no start date; their stages were saved at the same moment, so use that. */
    private LocalDate findStart(Habit habit) {
        LocalDate planned = habit.getStartDate() != null
                ? habit.getStartDate()
                : habit.getMilestones().stream().map(m -> m.getCreatedAt().toLocalDate())
                        .min(Comparator.naturalOrder()).orElse(today);
        return records.isEmpty() || planned.isBefore(records.firstKey()) ? planned : records.firstKey();
    }

    public LocalDate start() {
        return start;
    }

    public CheckIn record(LocalDate date) {
        return records.get(date);
    }

    public Set<DayOfWeek> daysOn(LocalDate date) {
        Map.Entry<LocalDate, Set<DayOfWeek>> version = schedule.floorEntry(date);
        return version == null ? EVERY_DAY : version.getValue();
    }

    /** Was (or is) the habit planned for this day? A recorded day always counts, even if the days changed later. */
    public boolean isPlanned(LocalDate date) {
        CheckIn record = records.get(date);
        if (record != null) return record.getStatus() != CheckInStatus.RESCHEDULED;
        if (date.isBefore(start) || (endedOn != null && !date.isBefore(endedOn))) return false;
        if (isPaused(date)) return false;
        return movedTo.contains(date) || daysOn(date).contains(date.getDayOfWeek());
    }

    public boolean isPaused(LocalDate date) {
        return pauses.stream().anyMatch(pause -> pause.covers(date));
    }

    public boolean isOpen(LocalDate date) {
        return isPlanned(date) && records.get(date) == null;
    }

    public DayDTO.State state(LocalDate date) {
        CheckIn record = records.get(date);
        if (record != null) return DayDTO.State.valueOf(record.getStatus().name());
        if (!isPlanned(date)) return isPaused(date) ? DayDTO.State.PAUSED : DayDTO.State.REST;
        return date.isBefore(today) ? DayDTO.State.NO_RECORD : DayDTO.State.UPCOMING;
    }

    public List<DayDTO> days(LocalDate from, LocalDate to) {
        return from.datesUntil(to.plusDays(1)).map(date -> new DayDTO(date, state(date))).toList();
    }

    /** Counts up to today. Today only counts once something is recorded: it isn't missed while it's still going. */
    public ProgressCountDTO count(LocalDate from, LocalDate to) {
        LocalDate first = from.isBefore(start) ? start : from;
        LocalDate last = to.isAfter(today) ? today : to;
        ProgressCountDTO count = new ProgressCountDTO();
        for (LocalDate date = first; !date.isAfter(last); date = date.plusDays(1)) {
            switch (state(date)) {
                case COMPLETED -> count.setCompleted(count.getCompleted() + 1);
                case MINIMUM -> count.setMinimum(count.getMinimum() + 1);
                case SKIPPED -> count.setSkipped(count.getSkipped() + 1);
                case NO_RECORD -> { }
                case RESCHEDULED -> {
                    count.setRescheduled(count.getRescheduled() + 1);
                    continue;
                }
                default -> {
                    continue;
                }
            }
            count.setPlanned(count.getPlanned() + 1);
        }
        return count;
    }

    public ProgressCountDTO lastDays(int days) {
        return count(today.minusDays(days - 1L), today);
    }

    /** Monday-based weeks, oldest first, ending with the current one. */
    public List<WeekDTO> weeks(int howMany) {
        LocalDate thisWeek = weekStart(today);
        return Stream.iterate(thisWeek.minusWeeks(howMany - 1L), week -> week.plusWeeks(1))
                .limit(howMany)
                .map(week -> new WeekDTO(week, count(week, week.plusDays(6))))
                .toList();
    }

    public static LocalDate weekStart(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /**
     * Full sessions in a row. Rest days, breaks, moved sessions and small versions neither break it nor add to it;
     * nor does today, until it's over.
     */
    public int currentStreak() {
        int streak = 0;
        for (LocalDate date = today; !date.isBefore(start); date = date.minusDays(1)) {
            switch (state(date)) {
                case COMPLETED -> streak++;
                case SKIPPED, NO_RECORD -> {
                    return streak;
                }
                default -> { }
            }
        }
        return streak;
    }

    /** Which full session this was: 1 for the first, 2 for the second... */
    public int sessionNumber(LocalDate date) {
        return (int) records.headMap(date, true).values().stream()
                .filter(record -> record.getStatus() == CheckInStatus.COMPLETED).count();
    }

    public LocalDate next() {
        for (int i = 0; i <= 14; i++) {
            if (isOpen(today.plusDays(i))) return today.plusDays(i);
        }
        return null;
    }

    /** The latest planned day before today, if it has no record. Once today is done the user is back on track. */
    public LocalDate missed() {
        DayDTO.State now = state(today);
        if (now == DayDTO.State.COMPLETED || now == DayDTO.State.MINIMUM || isPaused(today)) return null;
        for (int i = 1; i <= RECOVERY_DAYS; i++) {
            LocalDate date = today.minusDays(i);
            if (isPaused(date)) return null; // coming back from a break is a fresh start
            if (isPlanned(date)) return isOpen(date) ? date : null;
        }
        return null;
    }

    public List<LocalDate> freeDays() {
        return today.datesUntil(today.plusDays(RECOVERY_DAYS))
                .filter(date -> !date.isBefore(start) && !isPlanned(date) && !isPaused(date) && records.get(date) == null)
                .toList();
    }
}
