package com.johnson.habit.service;

import com.johnson.habit.dto.habit.ProgressCountDTO;
import com.johnson.habit.dto.habit.WeeklyReflectionRequest;
import com.johnson.habit.dto.habit.WeeklyReviewDTO;
import com.johnson.habit.dto.habit.WeeklyReviewDTO.*;
import com.johnson.habit.entity.*;
import com.johnson.habit.entity.enums.EventType;
import com.johnson.habit.entity.enums.MissReason;
import com.johnson.habit.repository.*;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.response.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class WeeklyReviewService {
    private final UserRepository users;
    private final HabitRepository habits;
    private final WeeklyReflectionRepository reflections;
    private final ProductEventRepository events;
    private final GroupMemberRepository memberships;
    private final EventLog eventLog;
    private final LiveEventService liveEvents;

    /** The week worth looking back on: on Sunday the one that's ending, otherwise the last full one. */
    public static LocalDate reviewWeek(LocalDate today) {
        LocalDate thisWeek = HabitCalendar.weekStart(today);
        return today.getDayOfWeek() == DayOfWeek.SUNDAY ? thisWeek : thisWeek.minusWeeks(1);
    }

    @Transactional(readOnly = true)
    public SuccessResponse<WeeklyReviewDTO> review(String username, LocalDate week, LocalDate today, ZoneId zone) {
        return SuccessResponse.ok("Review ready", build(username, checked(week, today), today, zone));
    }

    public SuccessResponse<WeeklyReviewDTO> save(String username, WeeklyReflectionRequest request, LocalDate today, ZoneId zone) {
        LocalDate week = checked(request.getWeekStart(), today);
        // Locked so a double tap can't save the same week twice.
        UserEntity user = users.findByUsernameForUpdate(username);
        WeeklyReflection reflection = reflections.findByUserUsernameAndWeekStart(username, week).orElseGet(() -> {
            WeeklyReflection created = new WeeklyReflection();
            created.setUser(user);
            created.setWeekStart(week);
            return created;
        });
        if (reflection.getCompletedAt() == null) eventLog.record(user.getId(), EventType.WEEKLY_REFLECTION_COMPLETED, null);
        String focus = request.getFocus();
        reflection.setFocus(focus == null || focus.isBlank() ? null : focus.trim());
        reflection.setSquadFeeling(request.getSquadFeeling());
        reflection.setCompletedAt(Instant.now());
        reflections.saveAndFlush(reflection);
        WeeklyReviewDTO review = build(username, week, today, zone);
        if (week.equals(reviewWeek(today)) && review.getTotal().getPlanned() > 0) liveEvents.reflected(user, today);
        return SuccessResponse.ok("Saved", review);
    }

    /** The focus the user chose for this week, when they looked back on the last one. */
    @Transactional(readOnly = true)
    public String currentFocus(String username, LocalDate today) {
        return reflections.findByUserUsernameAndWeekStart(username, HabitCalendar.weekStart(today).minusWeeks(1))
                .map(WeeklyReflection::getFocus).orElse(null);
    }

    @Transactional(readOnly = true)
    public boolean isReviewed(String username, LocalDate week) {
        return reflections.findByUserUsernameAndWeekStart(username, week).isPresent();
    }

    private LocalDate checked(LocalDate week, LocalDate today) {
        if (week == null) return reviewWeek(today);
        if (week.getDayOfWeek() != DayOfWeek.MONDAY || week.isAfter(today)) {
            throw ApiException.badRequest("Weeks start on a Monday and can't be in the future");
        }
        return week;
    }

    private WeeklyReviewDTO build(String username, LocalDate week, LocalDate today, ZoneId zone) {
        UserEntity user = users.findByUsername(username);
        if (user == null) throw ApiException.notFound("User not found");
        LocalDate weekEnd = week.plusDays(6);
        List<Habit> all = habits.findAllByUser(user);

        WeeklyReviewDTO review = new WeeklyReviewDTO();
        review.setWeekStart(week);
        review.setWeekEnd(weekEnd);

        ProgressCountDTO total = new ProgressCountDTO();
        List<HabitWeek> perHabit = new ArrayList<>();
        Map<MissReason, Integer> reasons = new EnumMap<>(MissReason.class);
        List<Adjustment> adjustments = new ArrayList<>();
        Set<UUID> planEdits = events.findAllByUserIdAndTypeAndCreatedAtBetween(user.getId(), EventType.HABIT_PLAN_UPDATED.name(),
                        week.atStartOfDay(zone).toInstant(), weekEnd.plusDays(1).atStartOfDay(zone).toInstant())
                .stream().map(ProductEvent::getSubjectId).collect(Collectors.toSet());

        for (Habit habit : all) {
            HabitCalendar calendar = new HabitCalendar(habit, today);
            ProgressCountDTO count = calendar.count(week, weekEnd);
            total = total.plus(count);
            if (count.getPlanned() > 0) perHabit.add(new HabitWeek(habit.getHabitId(), habit.getTitle(), count));
            habit.getCheckIns().stream()
                    .filter(c -> c.getReason() != null && within(c.getCheckInDate().toLocalDate(), week, weekEnd))
                    .forEach(c -> reasons.merge(c.getReason(), 1, Integer::sum));

            if (count.getRescheduled() > 0) adjustments.add(adjustment(habit, AdjustmentKind.MOVED));
            if (habit.getPauses().stream().anyMatch(p -> within(p.getPausedFrom(), week, weekEnd))) {
                adjustments.add(adjustment(habit, AdjustmentKind.PAUSED));
            }
            boolean daysChanged = habit.getSchedules().stream()
                    .anyMatch(s -> within(s.getEffectiveFrom(), week, weekEnd) && s.getEffectiveFrom().isAfter(calendar.start()));
            if (daysChanged) adjustments.add(adjustment(habit, AdjustmentKind.DAYS_CHANGED));
            else if (planEdits.contains(habit.getHabitId())) adjustments.add(adjustment(habit, AdjustmentKind.PLAN_CHANGED));
        }
        perHabit.sort(Comparator.comparingDouble((HabitWeek h) -> rate(h.progress())).reversed()
                .thenComparing(HabitWeek::title));

        review.setTotal(total);
        review.setHabits(perHabit);
        review.setMostConsistent(standout(perHabit));
        review.setReasons(reasons.entrySet().stream().map(e -> new ReasonCount(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingInt(ReasonCount::count).reversed()).toList());
        review.setAdjustments(adjustments);
        review.setInsights(Insights.find(all, today));
        review.setSuggestedFocus(suggestFocus(perHabit));
        review.setInSquad(!memberships.findAllByUser(user).isEmpty());
        reflections.findByUserUsernameAndWeekStart(username, week).ifPresent(saved -> {
            review.setCompleted(true);
            review.setFocus(saved.getFocus());
            review.setSquadFeeling(saved.getSquadFeeling());
        });
        return review;
    }

    /** Best rate, but only with at least two sessions behind it and nobody tied with it. */
    private static String standout(List<HabitWeek> sorted) {
        if (sorted.size() < 2) return null;
        HabitWeek best = sorted.getFirst();
        boolean clear = best.progress().getCompleted() >= 2 && rate(best.progress()) > rate(sorted.get(1).progress());
        return clear ? best.title() : null;
    }

    private static String suggestFocus(List<HabitWeek> sorted) {
        if (sorted.isEmpty()) return null;
        HabitWeek hardest = sorted.getLast();
        if (hardest.progress().getPlanned() >= 2 && rate(hardest.progress()) < 0.5) {
            return "Make \"%s\" easier to start".formatted(hardest.title());
        }
        return "Keep \"%s\" going as it is".formatted(sorted.getFirst().title());
    }

    private static Adjustment adjustment(Habit habit, AdjustmentKind kind) {
        return new Adjustment(habit.getHabitId(), habit.getTitle(), kind);
    }

    private static double rate(ProgressCountDTO count) {
        return Insights.rate(count.getCompleted(), count.getPlanned());
    }

    private static boolean within(LocalDate date, LocalDate from, LocalDate to) {
        return !date.isBefore(from) && !date.isAfter(to);
    }
}
