package com.johnson.habit.service;

import com.johnson.habit.dto.habit.DayDTO.State;
import com.johnson.habit.dto.habit.ProgressCountDTO;
import com.johnson.habit.entity.*;
import com.johnson.habit.entity.enums.CheckInStatus;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;

import static java.time.DayOfWeek.*;
import static org.junit.jupiter.api.Assertions.*;

class HabitCalendarTest {
    private static final LocalDate MON = LocalDate.of(2026, 6, 1);

    private static Habit habit(LocalDate start, DayOfWeek first, DayOfWeek... rest) {
        Habit habit = new Habit();
        habit.setStartDate(start);
        days(habit, start, first, rest);
        return habit;
    }

    private static void days(Habit habit, LocalDate from, DayOfWeek first, DayOfWeek... rest) {
        HabitSchedule schedule = new HabitSchedule();
        schedule.setEffectiveFrom(from);
        schedule.setDays(EnumSet.of(first, rest));
        habit.getSchedules().add(schedule);
    }

    private static CheckIn record(Habit habit, LocalDate date, CheckInStatus status) {
        CheckIn checkIn = new CheckIn();
        checkIn.setCheckInDate(date.atStartOfDay());
        checkIn.setStatus(status);
        habit.getCheckIns().add(checkIn);
        return checkIn;
    }

    @Test
    void fourOfFivePlannedAndTheMissingDayIsNotCalledSkipped() {
        Habit habit = habit(MON, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        for (int i : new int[]{0, 1, 3, 4}) record(habit, MON.plusDays(i), CheckInStatus.COMPLETED);
        HabitCalendar calendar = new HabitCalendar(habit, MON.plusDays(6));

        assertEquals(count(5, 4, 0), calendar.count(MON, MON.plusDays(6)));
        assertEquals(State.NO_RECORD, calendar.state(MON.plusDays(2)));
        assertEquals(State.REST, calendar.state(MON.plusDays(5)));
    }

    @Test
    void restDaysAndUnfinishedTodayDoNotBreakAStreak() {
        Habit habit = habit(MON, MONDAY, WEDNESDAY, FRIDAY);
        record(habit, MON, CheckInStatus.COMPLETED);
        record(habit, MON.plusDays(2), CheckInStatus.COMPLETED);

        assertEquals(2, new HabitCalendar(habit, MON.plusDays(4)).currentStreak());
        assertEquals(0, new HabitCalendar(habit, MON.plusDays(5)).currentStreak());
    }

    @Test
    void todayIsNotCountedUntilSomethingIsRecorded() {
        Habit habit = habit(MON, MONDAY, TUESDAY);
        assertEquals(count(0, 0, 0), new HabitCalendar(habit, MON).lastDays(7));
        record(habit, MON, CheckInStatus.SKIPPED);
        assertEquals(count(1, 0, 1), new HabitCalendar(habit, MON).lastDays(7));
    }

    @Test
    void aMovedSessionCountsOnceOnItsNewDayAndKeepsTheStreak() {
        Habit habit = habit(MON, MONDAY, WEDNESDAY);
        record(habit, MON, CheckInStatus.COMPLETED);
        record(habit, MON.plusDays(2), CheckInStatus.RESCHEDULED).setRescheduledTo(MON.plusDays(3));

        HabitCalendar thursday = new HabitCalendar(habit, MON.plusDays(3));
        assertTrue(thursday.isOpen(MON.plusDays(3)));
        assertEquals(1, thursday.currentStreak());
        assertEquals(new ProgressCountDTO(1, 1, 0, 0, 1), thursday.lastDays(7));

        record(habit, MON.plusDays(3), CheckInStatus.COMPLETED);
        thursday = new HabitCalendar(habit, MON.plusDays(3));
        assertEquals(2, thursday.currentStreak());
        assertEquals(new ProgressCountDTO(2, 2, 0, 0, 1), thursday.lastDays(7));
    }

    @Test
    void changingTheDaysDoesNotRewritePastWeeks() {
        Habit habit = habit(MON, MONDAY, EnumSet.complementOf(EnumSet.of(MONDAY)).toArray(DayOfWeek[]::new));
        LocalDate nextMonday = MON.plusWeeks(1);
        days(habit, nextMonday, MONDAY);

        HabitCalendar calendar = new HabitCalendar(habit, nextMonday.plusDays(6));
        assertEquals(7, calendar.count(MON, MON.plusDays(6)).getPlanned());
        assertEquals(1, calendar.count(nextMonday, nextMonday.plusDays(6)).getPlanned());
    }

    @Test
    void missedIsOnlyTheLatestPlannedDayAndClearsOnceBackOnTrack() {
        Habit habit = habit(MON, MONDAY, WEDNESDAY, FRIDAY);
        assertEquals(MON.plusDays(2), new HabitCalendar(habit, MON.plusDays(4)).missed());
        record(habit, MON.plusDays(4), CheckInStatus.COMPLETED);
        assertNull(new HabitCalendar(habit, MON.plusDays(4)).missed());
        assertNull(new HabitCalendar(habit, MON.plusDays(5)).missed());
        assertNull(new HabitCalendar(habit(MON, MONDAY), MON).missed());
    }

    @Test
    void freeDaysExcludePlannedOnesSoDailyHabitsHaveNone() {
        assertEquals(List.of(MON.plusDays(1), MON.plusDays(3), MON.plusDays(5), MON.plusDays(6)),
                new HabitCalendar(habit(MON, MONDAY, WEDNESDAY, FRIDAY), MON).freeDays());
        assertEquals(List.of(), new HabitCalendar(habit(MON, MONDAY, DayOfWeek.values()), MON).freeDays());
    }

    @Test
    void habitsFromBeforeSchedulesExistedAreDailyFromTheirStagesDate() {
        Habit legacy = new Habit();
        Milestone stage = new Milestone();
        stage.setCreatedAt(MON.atTime(9, 30));
        legacy.getMilestones().add(stage);

        HabitCalendar calendar = new HabitCalendar(legacy, MON.plusDays(3));
        assertEquals(MON, calendar.start());
        assertEquals(3, calendar.lastDays(30).getPlanned());
        assertEquals(MON.plusDays(3), calendar.next());
    }

    @Test
    void aStoppedHabitHasNothingPlannedFromThatDayOn() {
        Habit habit = habit(MON, MONDAY, TUESDAY, WEDNESDAY);
        habit.setEndedOn(MON.plusDays(1));
        HabitCalendar calendar = new HabitCalendar(habit, MON.plusDays(6));
        assertEquals(1, calendar.lastDays(7).getPlanned());
        assertNull(calendar.next());
    }

    @Test
    void aSmallVersionIsNeverCountedAsAFullSessionAndNeitherBreaksNorAddsToAStreak() {
        Habit habit = habit(MON, MONDAY, TUESDAY, WEDNESDAY);
        record(habit, MON, CheckInStatus.COMPLETED);
        record(habit, MON.plusDays(1), CheckInStatus.MINIMUM);
        record(habit, MON.plusDays(2), CheckInStatus.COMPLETED);
        HabitCalendar calendar = new HabitCalendar(habit, MON.plusDays(2));
        assertEquals(new ProgressCountDTO(3, 2, 1, 0, 0), calendar.lastDays(7));
        assertEquals(2, calendar.currentStreak());
        assertEquals(2, calendar.sessionNumber(MON.plusDays(2)));
    }

    @Test
    void pausedDaysAreNotPlannedMissedOrOfferedAndComingBackIsAFreshStart() {
        Habit habit = habit(MON, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        record(habit, MON, CheckInStatus.COMPLETED);
        HabitPause pause = new HabitPause();
        pause.setPausedFrom(MON.plusDays(2));
        habit.getPauses().add(pause);

        HabitCalendar away = new HabitCalendar(habit, MON.plusDays(4));
        assertEquals(State.PAUSED, away.state(MON.plusDays(3)));
        assertEquals(2, away.lastDays(7).getPlanned()); // Monday done, Tuesday not recorded
        assertNull(away.next());
        assertNull(away.missed());
        assertEquals(List.of(), away.freeDays());

        pause.setResumedOn(MON.plusDays(4));
        HabitCalendar back = new HabitCalendar(habit, MON.plusDays(4));
        assertTrue(back.isOpen(MON.plusDays(4)));
        assertNull(back.missed());
    }

    @Test
    void daysOutsideTheHabitsLifeAreNeitherMissedNorRestDays() {
        Habit habit = habit(MON.plusDays(2), MONDAY, DayOfWeek.values());
        habit.setEndedOn(MON.plusDays(5));
        HabitCalendar calendar = new HabitCalendar(habit, MON.plusDays(6));
        assertEquals(State.NOT_STARTED, calendar.state(MON));
        assertEquals(State.NOT_STARTED, calendar.state(MON.plusDays(1)));
        assertEquals(State.NO_RECORD, calendar.state(MON.plusDays(2)));
        assertEquals(State.NO_RECORD, calendar.state(MON.plusDays(4)));
        assertEquals(State.STOPPED, calendar.state(MON.plusDays(5)));
        assertEquals(count(3, 0, 0), calendar.count(MON.minusWeeks(2), MON.plusDays(6)));
    }

    /** Every day the calendar shows as missed is a day the counts call missed, whatever happened to the plan. */
    @Test
    void theCalendarAndTheCountsAgree() {
        Habit habit = habit(MON.plusDays(1), MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        days(habit, MON.plusDays(8), TUESDAY, THURSDAY);
        HabitPause pause = new HabitPause();
        pause.setPausedFrom(MON.plusDays(15));
        pause.setResumedOn(MON.plusDays(18));
        habit.getPauses().add(pause);
        record(habit, MON.plusDays(1), CheckInStatus.COMPLETED);
        record(habit, MON.plusDays(3), CheckInStatus.RESCHEDULED).setRescheduledTo(MON.plusDays(5));
        record(habit, MON.plusDays(8), CheckInStatus.SKIPPED);
        LocalDate to = MON.plusDays(20);
        HabitCalendar calendar = new HabitCalendar(habit, MON.plusDays(21));

        List<LocalDate> missed = calendar.days(MON.minusDays(7), to).stream()
                .filter(day -> day.getState() == State.NO_RECORD).map(day -> day.getDate()).toList();
        // Wed and Fri of week 1, the moved session on Saturday, Monday of week 2 under the old plan, Thursday under the
        // new one; in week 3 Monday isn't planned any more and Tuesday to Thursday fall in the break.
        assertEquals(List.of(MON.plusDays(2), MON.plusDays(4), MON.plusDays(5), MON.plusDays(7), MON.plusDays(10)), missed);
        ProgressCountDTO count = calendar.count(MON.minusDays(7), to);
        assertEquals(missed.size(), count.getPlanned() - count.getCompleted() - count.getMinimum() - count.getSkipped());
    }

    private static ProgressCountDTO count(int planned, int completed, int skipped) {
        return new ProgressCountDTO(planned, completed, 0, skipped, 0);
    }
}
