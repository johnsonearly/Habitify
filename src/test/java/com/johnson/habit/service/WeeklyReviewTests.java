package com.johnson.habit.service;

import com.johnson.habit.dto.UserDTO;
import com.johnson.habit.dto.dashboard.DashboardStatsDTO;
import com.johnson.habit.dto.habit.*;
import com.johnson.habit.entity.enums.Gender;
import com.johnson.habit.entity.enums.MissReason;
import com.johnson.habit.response.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class WeeklyReviewTests {
    private static final LocalDate MON = LocalDate.of(2026, 6, 1);
    private static final ZoneId ZONE = ZoneId.of("Africa/Lagos");

    @Autowired WeeklyReviewService reviews;
    @Autowired HabitService habits;
    @Autowired UserService users;
    private String user;

    @BeforeEach
    void someone() {
        user = "w" + UUID.randomUUID();
        UserDTO dto = new UserDTO();
        dto.setUsername(user);
        dto.setPassword("pw");
        dto.setDateOfBirth("2000-01-01");
        dto.setGender(Gender.MALE);
        dto.setFirstName("Wes");
        dto.setLastName("Test");
        users.createUser(dto, java.time.LocalDate.now());
    }

    @Test
    void countsWhatHappenedWithoutMixingSmallVersionsIntoFullSessions() {
        UUID study = habit("Study", DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY);
        UUID read = habit("Read", DayOfWeek.MONDAY, DayOfWeek.TUESDAY);
        checkIn(study, MON, false);
        checkIn(study, MON.plusDays(1), true);
        skip(study, MON.plusDays(2), MissReason.TIRED);
        RescheduleRequest move = new RescheduleRequest();
        move.setDate(MON.plusDays(3));
        move.setTo(MON.plusDays(5));
        habits.reschedule(user, study, move, MON.plusDays(3));
        checkIn(read, MON, false);
        checkIn(read, MON.plusDays(1), false);

        WeeklyReviewDTO review = reviews.review(user, null, MON.plusDays(6), ZONE).getData();
        assertEquals(MON, review.getWeekStart());
        // Study: Mon full, Tue small, Wed skipped, Thu moved to Sat (nothing recorded), Fri nothing recorded
        assertEquals(new ProgressCountDTO(7, 3, 1, 1, 1), review.getTotal());
        assertEquals("Read", review.getMostConsistent());
        assertEquals(List.of(new WeeklyReviewDTO.ReasonCount(MissReason.TIRED, 1)), review.getReasons());
        assertEquals(WeeklyReviewDTO.AdjustmentKind.MOVED, review.getAdjustments().getFirst().kind());
        assertEquals("Make \"Study\" easier to start", review.getSuggestedFocus());
        assertEquals(List.of(), review.getInsights()); // one week is not a pattern
    }

    @Test
    void theSavedFocusShowsOnTheDashboardTheWeekAfter() {
        habit("Read", DayOfWeek.values());
        LocalDate nextMonday = MON.plusWeeks(1);
        DashboardStatsDTO before = habits.getDashboardStats(user, nextMonday).getData();
        assertEquals(MON, before.getReviewWeek());
        assertNull(before.getFocus());

        WeeklyReflectionRequest request = new WeeklyReflectionRequest();
        request.setWeekStart(MON);
        request.setFocus("  Read before bed ");
        assertTrue(reviews.save(user, request, nextMonday, ZONE).getData().isCompleted());

        DashboardStatsDTO after = habits.getDashboardStats(user, nextMonday).getData();
        assertNull(after.getReviewWeek());
        assertEquals("Read before bed", after.getFocus());
        assertNull(habits.getDashboardStats(user, nextMonday.plusWeeks(1)).getData().getFocus());

        request.setWeekStart(MON.plusDays(1));
        assertThrows(ApiException.class, () -> reviews.save(user, request, nextMonday, ZONE));
    }

    @Test
    void aWeekdayPatternNeedsSeveralWeeksBehindIt() {
        UUID run = habit("Run", DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
        for (int week = 0; week < 4; week++) {
            LocalDate wednesday = MON.plusWeeks(week).plusDays(2);
            assertTrue(insights(wednesday).stream().noneMatch(i -> i.getKind() == InsightDTO.Kind.PATTERN), "week " + week);
            checkIn(run, MON.plusWeeks(week), false);
        }
        List<InsightDTO> found = insights(MON.plusWeeks(4));
        assertEquals(1, found.size());
        assertEquals("Over the last six weeks you did \"Run\" on 4 of 4 Mondays, and 0 of 4 Fridays.", found.getFirst().getText());
        assertEquals("time", found.getFirst().getPlanField());
    }

    @Test
    void aReasonIsRepeatedBackOnlyOnceItHasComeUpThreeTimes() {
        UUID run = habit("Run", DayOfWeek.values());
        skip(run, MON, MissReason.NO_TIME);
        skip(run, MON.plusDays(1), MissReason.NO_TIME);
        assertEquals(List.of(), insights(MON.plusDays(1)));
        skip(run, MON.plusDays(2), MissReason.NO_TIME);
        assertEquals("duration", insights(MON.plusDays(2)).getFirst().getPlanField());
    }

    private List<InsightDTO> insights(LocalDate today) {
        return reviews.review(user, null, today, ZONE).getData().getInsights();
    }

    private UUID habit(String title, DayOfWeek... days) {
        HabitPlanRequest plan = new HabitPlanRequest();
        plan.setTitle(title);
        plan.setScheduledDays(new HashSet<>(List.of(days)));
        return habits.createHabit(user, plan, MON).getData().getHabitId();
    }

    private void checkIn(UUID habit, LocalDate day, boolean minimum) {
        CheckInRequest request = new CheckInRequest();
        request.setHabitId(habit);
        request.setMinimum(minimum);
        habits.checkInToHabit(user, request, day);
    }

    private void skip(UUID habit, LocalDate day, MissReason reason) {
        SkipRequest request = new SkipRequest();
        request.setDate(day);
        request.setReason(reason);
        habits.skip(user, habit, request, day);
    }
}
