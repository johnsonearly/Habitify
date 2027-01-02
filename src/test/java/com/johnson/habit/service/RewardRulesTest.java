package com.johnson.habit.service;

import com.johnson.habit.dto.reward.ChallengeDTO;
import com.johnson.habit.entity.CheckIn;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.HabitPause;
import com.johnson.habit.entity.HabitSchedule;
import com.johnson.habit.entity.enums.Achievement;
import com.johnson.habit.entity.enums.CheckInStatus;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import static com.johnson.habit.entity.enums.Achievement.*;
import static com.johnson.habit.entity.enums.CheckInStatus.*;
import static java.time.DayOfWeek.*;
import static org.junit.jupiter.api.Assertions.*;

/** The rules behind achievements, levels and the weekly challenge, without a database. */
class RewardRulesTest {
    private static final LocalDate MON = LocalDate.of(2026, 6, 1);

    private static Habit habit(LocalDate start, DayOfWeek first, DayOfWeek... rest) {
        Habit habit = new Habit();
        habit.setTitle("Read");
        habit.setStartDate(start);
        HabitSchedule schedule = new HabitSchedule();
        schedule.setEffectiveFrom(start);
        schedule.setDays(EnumSet.of(first, rest));
        habit.getSchedules().add(schedule);
        return habit;
    }

    private static Habit daily(LocalDate start) {
        return habit(start, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY);
    }

    private static CheckIn record(Habit habit, LocalDate date, CheckInStatus status) {
        CheckIn checkIn = new CheckIn();
        checkIn.setCheckInDate(date.atStartOfDay());
        checkIn.setStatus(status);
        habit.getCheckIns().add(checkIn);
        return checkIn;
    }

    private static Map<Achievement, LocalDate> earned(LocalDate today, Habit... habits) {
        return new Achievements(Arrays.asList(habits), today).earned();
    }

    private static ChallengeDTO challenge(LocalDate today, Habit... habits) {
        return WeeklyChallenge.find(List.of(habits), today);
    }

    @Test
    void nothingIsEarnedWithoutACheckIn() {
        assertTrue(earned(MON, daily(MON)).isEmpty());
        Habit skipped = daily(MON);
        record(skipped, MON, SKIPPED);
        assertTrue(earned(MON.plusDays(5), skipped).isEmpty());
    }

    @Test
    void threeDaysMeansThreeDaysNotThreeHabits() {
        Habit a = daily(MON), b = daily(MON), c = daily(MON);
        for (Habit habit : List.of(a, b, c)) record(habit, MON, COMPLETED);
        assertEquals(Map.of(FIRST_STEP, MON), earned(MON, a, b, c));
        record(a, MON.plusDays(1), MINIMUM);
        record(b, MON.plusDays(2), COMPLETED);
        assertEquals(MON.plusDays(2), earned(MON.plusDays(2), a, b, c).get(FINDING_YOUR_RHYTHM));
    }

    @Test
    void sessionsCountFullOnesAcrossHabits() {
        Habit a = daily(MON), b = daily(MON);
        for (int i = 0; i < 5; i++) record(a, MON.plusDays(i), COMPLETED);
        for (int i = 0; i < 4; i++) record(b, MON.plusDays(i), COMPLETED);
        CheckIn last = record(b, MON.plusDays(4), MINIMUM);
        assertFalse(earned(MON.plusDays(4), a, b).containsKey(SHOWING_UP));
        last.setStatus(COMPLETED);
        assertEquals(MON.plusDays(4), earned(MON.plusDays(4), a, b).get(SHOWING_UP));
        assertArrayEquals(new int[]{10, 25}, new Achievements(List.of(a, b), MON.plusDays(4)).progress(CONSISTENCY_BUILDER));
    }

    @Test
    void backOnTrackNeedsAMissBeforeTheSession() {
        Habit habit = habit(MON, MONDAY, WEDNESDAY, FRIDAY);
        record(habit, MON, COMPLETED);
        record(habit, MON.plusDays(2), COMPLETED); // Tuesday was a rest day
        assertFalse(earned(MON.plusDays(2), habit).containsKey(BACK_ON_TRACK));
        record(habit, MON.plusDays(7), COMPLETED); // Friday went by
        assertEquals(MON.plusDays(7), earned(MON.plusDays(7), habit).get(BACK_ON_TRACK));

        Habit lateStart = daily(MON);
        record(lateStart, MON.plusDays(3), COMPLETED);
        assertFalse(earned(MON.plusDays(3), lateStart).containsKey(BACK_ON_TRACK));
    }

    @Test
    void aBreakIsNotAMiss() {
        Habit habit = daily(MON);
        record(habit, MON, COMPLETED);
        HabitPause pause = new HabitPause();
        pause.setPausedFrom(MON.plusDays(1));
        pause.setResumedOn(MON.plusDays(5));
        habit.getPauses().add(pause);
        record(habit, MON.plusDays(5), COMPLETED);
        assertFalse(earned(MON.plusDays(5), habit).containsKey(BACK_ON_TRACK));
    }

    @Test
    void aFullWeekIsEveryPlannedDayOnceNoneAreLeft() {
        Habit habit = habit(MON, MONDAY, WEDNESDAY, FRIDAY);
        record(habit, MON, COMPLETED);
        record(habit, MON.plusDays(2), MINIMUM);
        assertFalse(earned(MON.plusDays(2), habit).containsKey(FULL_WEEK));
        record(habit, MON.plusDays(4), COMPLETED);
        assertEquals(MON.plusDays(4), earned(MON.plusDays(4), habit).get(FULL_WEEK));

        // Two sessions are too few, and days before the habit started aren't held against it.
        Habit late = daily(MON.plusDays(5));
        record(late, MON.plusDays(5), COMPLETED);
        record(late, MON.plusDays(6), COMPLETED);
        assertFalse(earned(MON.plusDays(6), late).containsKey(FULL_WEEK));
        Habit thursday = daily(MON.plusDays(3));
        for (int i = 3; i < 7; i++) record(thursday, MON.plusDays(i), COMPLETED);
        assertEquals(MON.plusDays(6), earned(MON.plusDays(6), thursday).get(FULL_WEEK));
    }

    @Test
    void theChallengeFollowsTheScheduleAndLeavesRoom() {
        Habit three = habit(MON.minusWeeks(2), MONDAY, WEDNESDAY, FRIDAY);
        ChallengeDTO challenge = challenge(MON, three);
        assertEquals(3, challenge.getPlanned());
        assertEquals(2, challenge.getTarget());
        assertEquals(3, challenge.getRemaining());
        assertEquals("Read", challenge.getHabitTitle());
        assertEquals(MON.plusDays(6), challenge.getEndsOn());
        assertEquals(List.of(2, 2, 3, 4, 4, 5, 8), List.of(2, 3, 4, 5, 6, 7, 10).stream().map(WeeklyChallenge::target).toList());

        assertNull(challenge(MON, habit(MON, TUESDAY)));
        assertNull(challenge(MON));
        assertNull(challenge(MON, three, daily(MON)).getHabitTitle());
    }

    @Test
    void weeksRunMondayToSunday() {
        Habit habit = daily(MON);
        for (int i = 0; i < 7; i++) record(habit, MON.plusDays(i), COMPLETED);
        assertEquals(7, challenge(MON.plusDays(6), habit).getDone());
        assertEquals(0, challenge(MON.plusDays(6), habit).getRemaining());
        assertEquals(0, challenge(MON.plusDays(7), habit).getDone());
        assertEquals(MON.plusDays(7), challenge(MON.plusDays(7), habit).getWeekStart());
    }

    @Test
    void aHabitStartedMidweekOnlyCountsFromThere() {
        ChallengeDTO alone = challenge(MON.plusDays(4), daily(MON.plusDays(4))); // Friday to Sunday
        assertEquals(3, alone.getPlanned());
        assertEquals(2, alone.getTarget());

        // Next to an older habit it can help, but it doesn't raise the target.
        Habit old = habit(MON, MONDAY, WEDNESDAY, FRIDAY);
        Habit added = daily(MON.plusDays(4));
        record(added, MON.plusDays(4), COMPLETED);
        ChallengeDTO both = challenge(MON.plusDays(4), old, added);
        assertEquals(2, both.getTarget());
        assertEquals(1, both.getDone());
    }

    @Test
    void breaksAndMovedSessionsLowerTheTargetAndMissesDoNot() {
        Habit habit = daily(MON.minusWeeks(1));
        assertEquals(5, challenge(MON.plusDays(3), habit).getTarget()); // three days missed already
        assertEquals(4, challenge(MON.plusDays(3), habit).getRemaining());
        HabitPause pause = new HabitPause();
        pause.setPausedFrom(MON.plusDays(4));
        habit.getPauses().add(pause);
        assertEquals(4, challenge(MON.plusDays(4), habit).getPlanned());
        assertEquals(0, challenge(MON.plusDays(4), habit).getRemaining());

        Habit moved = habit(MON, MONDAY, WEDNESDAY, FRIDAY);
        record(moved, MON.plusDays(4), RESCHEDULED).setRescheduledTo(MON.plusDays(8)); // into next week
        assertEquals(2, challenge(MON.plusDays(4), moved).getPlanned());
    }

    @Test
    void levelsHaveNamesAllTheWayUp() {
        assertEquals("Getting started", Progression.levelName(Progression.level(0)));
        assertEquals("Building momentum", Progression.levelName(Progression.level(299)));
        assertEquals("In your stride", Progression.levelName(9));
        assertEquals("Second nature", Progression.levelName(400));
    }
}
