package com.johnson.habit.service.serviceImpl;

import com.johnson.habit.entity.enums.EventType;
import com.johnson.habit.entity.enums.NotificationType;
import com.johnson.habit.entity.enums.PreferredTime;
import com.johnson.habit.repository.EncouragementRepository;
import com.johnson.habit.service.EventLog;
import com.johnson.habit.service.Insights;
import com.johnson.habit.service.Progression;
import com.johnson.habit.service.SessionMilestones;
import com.johnson.habit.service.WeeklyReviewService;
import com.johnson.habit.service.notification.NotificationService;
import java.time.Instant;
import java.time.LocalTime;
import com.johnson.habit.dto.event.EventNewsDTO;
import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.dto.dashboard.DashboardStatsDTO;
import com.johnson.habit.dto.habit.*;
import com.johnson.habit.entity.*;
import com.johnson.habit.entity.enums.CheckInStatus;
import com.johnson.habit.entity.enums.HabitCategory;
import com.johnson.habit.entity.enums.MissReason;
import com.johnson.habit.repository.CheckInRepository;
import com.johnson.habit.repository.HabitRepository;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.GroupTableService;
import com.johnson.habit.service.HabitCalendar;
import com.johnson.habit.service.HabitMapper;
import com.johnson.habit.service.HabitService;
import com.johnson.habit.service.LiveEventService;
import com.johnson.habit.service.RewardService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional
public class HabitServiceImpl implements HabitService {
    private static final int WEEKS_SHOWN = 8;

    private final HabitRepository habitRepository;
    private final CheckInRepository checkInRepository;
    private final UserRepository userRepository;
    private final GroupTableService groupTableService;
    private final EncouragementRepository encouragementRepository;
    private final WeeklyReviewService weeklyReviews;
    private final NotificationService notifications;
    private final EventLog events;
    private final RewardService rewards;
    private final LiveEventService liveEvents;

    @Override
    public SuccessResponse<HabitDTO> createHabit(String username, HabitPlanRequest plan, LocalDate today) {
        return SuccessResponse.ok("Habit created", saveGeneratedHabit(username, new Habit(), plan, today));
    }

    @Override
    public HabitDTO saveGeneratedHabit(String username, Habit habit, HabitPlanRequest plan, LocalDate today) {
        UserEntity user = findUser(username);
        habit.setUser(user);
        habit.setActive(true);
        habit.setStartDate(today);
        if (plan != null) {
            applyPlan(habit, plan);
            setDays(habit, plan.getScheduledDays(), today);
        }
        if (habit.getCategory() == null) habit.setCategory(HabitCategory.GENERAL);
        habit = habitRepository.save(habit);
        events.record(user.getId(), EventType.HABIT_CREATED, habit.getHabitId());

        if (plan != null && plan.isJoinSquad()) {
            groupTableService.findGroupByHabitCategory(habit, user, plan.getSharing());
        }
        return HabitMapper.toDTO(habit, today);
    }

    @Override
    public SuccessResponse<HabitDTO> updateHabit(String username, UUID habitId, HabitPlanRequest plan, LocalDate today) {
        Habit habit = findActiveHabit(username, habitId);
        applyPlan(habit, plan);
        if (!new HabitCalendar(habit, today).daysOn(today).equals(plan.getScheduledDays())) {
            setDays(habit, plan.getScheduledDays(), today);
        }
        groupTableService.renameSharedHabit(habit);
        events.record(habit.getUser().getId(), EventType.HABIT_PLAN_UPDATED, habitId);
        return SuccessResponse.ok("Habit updated", HabitMapper.toDTO(habit, today));
    }

    /** Stops a habit without deleting it: check-ins, XP and past progress stay. */
    @Override
    public SuccessResponse<HabitDTO> archiveHabit(String username, UUID habitId, LocalDate today) {
        Habit habit = findActiveHabit(username, habitId);
        habit.setActive(false);
        habit.setEndedOn(today);
        if (habit.getGroupId() != null) groupTableService.leave(username, habit.getGroupId());
        events.record(habit.getUser().getId(), EventType.HABIT_STOPPED, habitId);
        return SuccessResponse.ok("Habit stopped", HabitMapper.toDTO(habit, today));
    }

    /** Erases a habit and its history. XP already earned stays with the user. */
    @Override
    public SuccessResponse<Void> deleteHabit(String username, UUID habitId, LocalDate today) {
        UserEntity user = lockUser(username);
        Habit habit = findHabit(username, habitId);
        if (habit.getGroupId() != null) groupTableService.leave(username, habit.getGroupId());
        liveEvents.deleting(user, habit, today);
        encouragementRepository.deleteAllForHabit(habitId);
        notifications.forgetHabit(habitId);
        user.getHabits().remove(habit);
        habitRepository.delete(habit);
        events.record(user.getId(), EventType.HABIT_DELETED, habitId);
        return SuccessResponse.ok("Habit deleted", null);
    }

    /** Starts a break today. Paused days aren't planned, so they can't be missed. */
    @Override
    public SuccessResponse<HabitDTO> pause(String username, UUID habitId, LocalDate today) {
        lockUser(username);
        Habit habit = findActiveHabit(username, habitId);
        if (new HabitCalendar(habit, today).isPaused(today)) throw ApiException.conflict("Already paused");
        HabitPause pause = new HabitPause();
        pause.setHabit(habit);
        pause.setPausedFrom(today);
        habit.getPauses().add(pause);
        events.record(habit.getUser().getId(), EventType.HABIT_PAUSED, habitId);
        return SuccessResponse.ok("Paused", HabitMapper.toDTO(habit, today));
    }

    @Override
    public SuccessResponse<HabitDTO> resume(String username, UUID habitId, LocalDate today) {
        lockUser(username);
        Habit habit = findActiveHabit(username, habitId);
        HabitPause open = habit.getPauses().stream().filter(p -> p.covers(today)).findFirst()
                .orElseThrow(() -> ApiException.conflict("This habit isn't paused"));
        if (open.getPausedFrom().equals(today)) habit.getPauses().remove(open);
        else open.setResumedOn(today);
        events.record(habit.getUser().getId(), EventType.HABIT_RESUMED, habitId);
        return SuccessResponse.ok("Resumed", HabitMapper.toDTO(habit, today));
    }

    @Override
    @Transactional(readOnly = true)
    public SuccessResponse<HabitDTO> getHabit(String username, UUID habitId, LocalDate today) {
        return SuccessResponse.ok("Habit found", HabitMapper.toDTO(findHabit(username, habitId), today));
    }

    @Override
    @Transactional(readOnly = true)
    public SuccessResponse<HabitProgressDTO> getProgress(String username, UUID habitId, LocalDate today) {
        Habit habit = findHabit(username, habitId);
        HabitCalendar calendar = new HabitCalendar(habit, today);
        LocalDate thisWeek = HabitCalendar.weekStart(today);

        HabitProgressDTO progress = new HabitProgressDTO();
        progress.setHabit(HabitMapper.toDTO(habit, today));
        progress.setDays(calendar.days(thisWeek.minusWeeks(4), thisWeek.plusDays(6)));
        progress.setWeeks(calendar.weeks(WEEKS_SHOWN));
        progress.setLast30Days(calendar.lastDays(30));
        progress.setAllTime(calendar.count(calendar.start(), today));
        return SuccessResponse.ok("Progress found", progress);
    }

    @Override
    public SuccessResponse<HabitDTO> checkInToHabit(String username, CheckInRequest request, LocalDate today) {
        if (request.getDate() != null && !request.getDate().equals(today)) {
            throw ApiException.badRequest("That day is over, so it can't be checked in any more");
        }
        UserEntity user = lockUser(username);
        Habit habit = findActiveHabit(username, request.getHabitId());
        HabitCalendar calendar = new HabitCalendar(habit, today);

        // A skipped, moved or small session can still become a full one; that updates the same record.
        CheckIn checkIn = calendar.record(today);
        CheckInStatus before = checkIn == null ? null : checkIn.getStatus();
        CheckInStatus now = request.isMinimum() ? CheckInStatus.MINIMUM : CheckInStatus.COMPLETED;
        if (before == CheckInStatus.COMPLETED || before == now) {
            throw ApiException.conflict("Already checked in today");
        }
        if (checkIn == null && !calendar.isPlanned(today)) {
            throw ApiException.badRequest("This habit isn't planned for today");
        }
        RewardService.Standing standing = rewards.standing(user, today);
        if (checkIn == null) checkIn = newRecord(habit, today);
        checkIn.setPreviousStatus(before);
        checkIn.setPreviousReason(checkIn.getReason());
        checkIn.setPreviousRescheduledTo(checkIn.getRescheduledTo());
        checkIn.setLongestStreakBefore(habit.getLongestStreak());
        checkIn.setStatus(now);
        checkIn.setReason(null);
        checkIn.setRescheduledTo(null);
        checkInRepository.saveAndFlush(checkIn);

        habit.setCurrentStreak(new HabitCalendar(habit, today).currentStreak());
        habit.setLongestStreak(Math.max(habit.getLongestStreak(), habit.getCurrentStreak()));

        boolean full = now == CheckInStatus.COMPLETED;
        user.setXp(user.getXp() + Progression.xpFor(now) - Progression.xpFor(before));

        events.record(user.getId(), full ? EventType.HABIT_CHECKED_IN : EventType.MINIMUM_ACTION_COMPLETED, habit.getHabitId());
        if (full) {
            advanceStage(habit);
            celebrate(user, habit, today);
            groupTableService.sessionCompleted(habit, today);
        }
        HabitDTO answer = HabitMapper.toDTO(habit, today);
        EventNewsDTO event = liveEvents.checkedIn(user, today); // first, so its XP is part of the reward
        answer.setReward(rewards.give(user, standing, today));
        answer.getReward().setEvent(event);
        return SuccessResponse.ok("Check-in successful", answer);
    }

    @Override
    public SuccessResponse<HabitDTO> undoCheckIn(String username, UUID habitId, LocalDate today) {
        UserEntity user = lockUser(username);
        Habit habit = findActiveHabit(username, habitId);
        HabitCalendar calendar = new HabitCalendar(habit, today);
        CheckIn checkIn = calendar.record(today);
        CheckInStatus undone = checkIn == null ? null : checkIn.getStatus();
        if (undone != CheckInStatus.COMPLETED && undone != CheckInStatus.MINIMUM) {
            throw ApiException.conflict("There's no check-in to undo today");
        }
        CheckInStatus restored = checkIn.getPreviousStatus();
        RewardService.Standing standing = rewards.standing(user, today);

        if (undone == CheckInStatus.COMPLETED) {
            notifications.withdraw(user, milestoneKey(habit, calendar.sessionNumber(today)));
            notifications.withdrawAbout(user, checkIn.getId());
            encouragementRepository.deleteAllByCheckInId(checkIn.getId());
            stepBack(habit);
        }
        if (checkIn.getLongestStreakBefore() != null) habit.setLongestStreak(checkIn.getLongestStreakBefore());
        if (restored == null) {
            habit.getCheckIns().remove(checkIn);
            checkInRepository.delete(checkIn);
        } else {
            // Back to the small version, the skip or the move it replaced.
            checkIn.setStatus(restored);
            checkIn.setReason(checkIn.getPreviousReason());
            checkIn.setRescheduledTo(checkIn.getPreviousRescheduledTo());
            checkIn.setPreviousStatus(null);
            checkIn.setPreviousReason(null);
            checkIn.setPreviousRescheduledTo(null);
        }
        checkInRepository.flush();

        habit.setCurrentStreak(new HabitCalendar(habit, today).currentStreak());
        user.setXp(Math.max(0, user.getXp() - Progression.xpFor(undone) + Progression.xpFor(restored)));
        rewards.takeBack(user, standing, today);
        liveEvents.undone(user, today);
        events.record(user.getId(), EventType.CHECK_IN_UNDONE, habitId);
        if (undone == CheckInStatus.COMPLETED) groupTableService.sessionUndone(habit, today);
        return SuccessResponse.ok("Check-in undone", HabitMapper.toDTO(habit, today));
    }

    @Override
    public SuccessResponse<HabitDTO> skip(String username, UUID habitId, SkipRequest request, LocalDate today) {
        lockUser(username);
        Habit habit = findActiveHabit(username, habitId);
        requireOpenDay(habit, request.getDate(), today);

        saveNotDone(habit, request.getDate(), today, CheckInStatus.SKIPPED, request.getReason(), null);
        recordNotDone(habit, EventType.HABIT_SKIPPED, request.getDate(), today);
        return SuccessResponse.ok("Noted", HabitMapper.toDTO(habit, today));
    }

    @Override
    public SuccessResponse<HabitDTO> reschedule(String username, UUID habitId, RescheduleRequest request, LocalDate today) {
        lockUser(username);
        Habit habit = findActiveHabit(username, habitId);
        HabitCalendar calendar = requireOpenDay(habit, request.getDate(), today);
        if (!calendar.freeDays().contains(request.getTo())) {
            throw ApiException.badRequest("Pick a free day within the next week");
        }

        saveNotDone(habit, request.getDate(), today, CheckInStatus.RESCHEDULED, request.getReason(), request.getTo());
        recordNotDone(habit, EventType.HABIT_RESCHEDULED, request.getDate(), today);
        return SuccessResponse.ok("Moved", HabitMapper.toDTO(habit, today));
    }

    @Override
    @Transactional(readOnly = true)
    public SuccessResponse<List<HabitDTO>> getActiveHabits(String username, LocalDate today) {
        List<HabitDTO> habits = habitRepository.findAllByUser(findUser(username)).stream()
                .filter(Habit::isActive)
                .map(habit -> HabitMapper.toDTO(habit, today))
                .sorted(Comparator.comparing(HabitDTO::getPreferredTime, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(HabitDTO::getPlannedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(HabitDTO::getStartDate)
                        .thenComparing(HabitDTO::getHabitId))
                .toList();
        return SuccessResponse.ok(habits.isEmpty() ? "No habits found" : "Habits found", habits);
    }

    @Override
    @Transactional(readOnly = true)
    public SuccessResponse<DashboardStatsDTO> getDashboardStats(String username, LocalDate today) {
        UserEntity user = findUser(username);
        DashboardStatsDTO stats = new DashboardStatsDTO();

        ProgressCountDTO last7 = new ProgressCountDTO();
        ProgressCountDTO previous7 = new ProgressCountDTO();
        LocalDate firstWeek = HabitCalendar.weekStart(today).minusWeeks(WEEKS_SHOWN - 1L);
        List<WeekDTO> weeks = new ArrayList<>();
        for (int i = 0; i < WEEKS_SHOWN; i++) weeks.add(new WeekDTO(firstWeek.plusWeeks(i), new ProgressCountDTO()));

        // Stopped habits still count for the time they were running, so stopping one doesn't rewrite the past.
        List<Habit> all = habitRepository.findAllByUser(user);
        for (Habit habit : all) {
            HabitCalendar calendar = new HabitCalendar(habit, today);
            last7 = last7.plus(calendar.lastDays(7));
            previous7 = previous7.plus(calendar.count(today.minusDays(13), today.minusDays(7)));
            List<WeekDTO> habitWeeks = calendar.weeks(WEEKS_SHOWN);
            for (int i = 0; i < WEEKS_SHOWN; i++) {
                weeks.get(i).setProgress(weeks.get(i).getProgress().plus(habitWeeks.get(i).getProgress()));
            }
            if (!habit.isActive() || calendar.isPaused(today)) continue;
            stats.setActiveHabits(stats.getActiveHabits() + 1);
            if (calendar.isPlanned(today)) stats.setPlannedToday(stats.getPlannedToday() + 1);
            CheckIn record = calendar.record(today);
            if (record != null && record.getStatus() == CheckInStatus.COMPLETED) {
                stats.setCheckedInToday(stats.getCheckedInToday() + 1);
            }
        }
        stats.setLast7Days(last7);
        stats.setPrevious7Days(previous7);
        stats.setWeeks(weeks);
        stats.setInsight(Insights.find(all, today).stream().findFirst().orElse(null));
        stats.setChallenge(rewards.challenge(user, all, today));
        stats.setFocus(weeklyReviews.currentFocus(username, today));
        LocalDate reviewWeek = WeeklyReviewService.reviewWeek(today);
        WeekDTO reviewed = weeks.stream().filter(week -> week.getWeekStart().equals(reviewWeek)).findFirst().orElseThrow();
        if (reviewed.getProgress().getPlanned() > 0 && !weeklyReviews.isReviewed(username, reviewWeek)) {
            stats.setReviewWeek(reviewWeek);
        }
        return SuccessResponse.ok("Success", stats);
    }

    private UserEntity findUser(String username) {
        return Optional.ofNullable(userRepository.findByUsername(username))
                .orElseThrow(() -> ApiException.notFound("User not found"));
    }

    private UserEntity lockUser(String username) {
        return Optional.ofNullable(userRepository.findByUsernameForUpdate(username))
                .orElseThrow(() -> ApiException.notFound("User not found"));
    }

    private Habit findHabit(String username, UUID habitId) {
        return habitRepository.findByHabitIdAndUserUsername(habitId, username)
                .orElseThrow(() -> ApiException.notFound("Habit not found"));
    }

    private Habit findActiveHabit(String username, UUID habitId) {
        Habit habit = findHabit(username, habitId);
        if (!habit.isActive()) throw ApiException.conflict("This habit has been stopped");
        return habit;
    }

    private void applyPlan(Habit habit, HabitPlanRequest plan) {
        habit.setTitle(plan.getTitle().trim());
        habit.setTargetMinutes(plan.getTargetMinutes());
        habit.setPreferredTime(plan.getPreferredTime());
        habit.setCue(blankToNull(plan.getCue()));
        habit.setLocation(blankToNull(plan.getLocation()));
        habit.setMinimumAction(blankToNull(plan.getMinimumAction()));
        habit.setBackupPlan(blankToNull(plan.getBackupPlan()));
        // A drafted habit arrives with a description; only replace it with one the user wrote.
        String description = blankToNull(plan.getDescription());
        if (description != null || habit.getHabitId() != null) habit.setDescription(description);

        if (plan.getPlannedAt() == null && plan.getReminderMinutesBefore() != null) {
            throw ApiException.badRequest("Pick a time to be reminded about");
        }
        habit.setPlannedAt(plan.getPlannedAt());
        habit.setReminderMinutesBefore(plan.getReminderMinutesBefore());
        if (plan.getPlannedAt() != null) habit.setPreferredTime(partOfDay(plan.getPlannedAt()));
        if (plan.getCategory() != null) habit.setCategory(plan.getCategory());
    }

    private static PreferredTime partOfDay(LocalTime time) {
        if (time.getHour() < 12) return PreferredTime.MORNING;
        return time.getHour() < 17 ? PreferredTime.AFTERNOON : PreferredTime.EVENING;
    }

    private void celebrate(UserEntity user, Habit habit, LocalDate today) {
        int sessions = new HabitCalendar(habit, today).sessionNumber(today);
        if (!SessionMilestones.isMilestone(sessions)) return;
        notifications.notify(user, new NotificationService.Message(NotificationType.PROGRESS,
                milestoneKey(habit, sessions), sessions + " sessions of " + habit.getTitle(),
                "Each one was a choice to show up.", "/habits/" + habit.getHabitId(), habit.getHabitId()), Instant.now());
    }

    private static String milestoneKey(Habit habit, int sessions) {
        return "progress:" + habit.getHabitId() + ":" + sessions;
    }

    /** Explaining or moving a day that has already passed is what we call recovering from a miss. */
    private void recordNotDone(Habit habit, EventType type, LocalDate date, LocalDate today) {
        UUID userId = habit.getUser().getId();
        events.record(userId, type, habit.getHabitId());
        if (date.isBefore(today)) events.record(userId, EventType.RECOVERY_COMPLETED, habit.getHabitId());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** New days apply from today on; earlier days keep the plan they had. */
    private void setDays(Habit habit, Set<DayOfWeek> days, LocalDate today) {
        HabitSchedule version = habit.getSchedules().stream()
                .filter(s -> s.getEffectiveFrom().equals(today))
                .findFirst()
                .orElseGet(() -> {
                    HabitSchedule created = new HabitSchedule();
                    created.setHabit(habit);
                    created.setEffectiveFrom(today);
                    habit.getSchedules().add(created);
                    return created;
                });
        version.setDays(EnumSet.copyOf(days));
    }

    private HabitCalendar requireOpenDay(Habit habit, LocalDate date, LocalDate today) {
        HabitCalendar calendar = new HabitCalendar(habit, today);
        if (date.isAfter(today) || date.isBefore(today.minusDays(HabitCalendar.RECOVERY_DAYS))) {
            throw ApiException.badRequest("Only today and the last week can be changed");
        }
        if (calendar.record(date) != null) {
            throw ApiException.conflict("That day already has a record");
        }
        if (!calendar.isPlanned(date)) {
            throw ApiException.badRequest("This habit wasn't planned for that day");
        }
        return calendar;
    }

    private void saveNotDone(Habit habit, LocalDate date, LocalDate today, CheckInStatus status, MissReason reason, LocalDate movedTo) {
        CheckIn record = newRecord(habit, date);
        record.setStatus(status);
        record.setReason(reason);
        record.setRescheduledTo(movedTo);
        checkInRepository.saveAndFlush(record);
        habit.setCurrentStreak(new HabitCalendar(habit, today).currentStreak());
    }

    private CheckIn newRecord(Habit habit, LocalDate date) {
        CheckIn checkIn = new CheckIn();
        checkIn.setHabit(habit);
        checkIn.setCheckInDate(date.atStartOfDay());
        checkIn.setCreatedDate(LocalDateTime.now());
        habit.getCheckIns().add(checkIn);
        return checkIn;
    }

    /** Stages move on with sessions completed, not days elapsed, so time off never makes the habit harder. */
    private void advanceStage(Habit habit) {
        habit.setCurrentDay(habit.getCurrentDay() + 1);
        List<Milestone> stages = HabitMapper.stages(habit);
        for (int i = habit.getCurrentPhase(); i < stages.size() - 1; i++) {
            Milestone stage = stages.get(i);
            if (habit.getCurrentDay() < stage.getEndDay()) return;
            stage.setCompleted(true);
            stage.setCompletedAt(LocalDateTime.now());
            stage.setActive(false);
            stages.get(i + 1).setActive(true);
            habit.setCurrentPhase(i + 1);
        }
    }

    /** The opposite of advanceStage. Only reopens a stage that this one session had finished. */
    private void stepBack(Habit habit) {
        int before = habit.getCurrentDay();
        habit.setCurrentDay(Math.max(0, before - 1));
        List<Milestone> stages = HabitMapper.stages(habit);
        int phase = habit.getCurrentPhase();
        if (phase < 1 || phase >= stages.size()) return;
        Milestone finished = stages.get(phase - 1);
        if (before < finished.getEndDay() || habit.getCurrentDay() >= finished.getEndDay()) return;
        stages.get(phase).setActive(false);
        finished.setCompleted(false);
        finished.setCompletedAt(null);
        finished.setActive(true);
        habit.setCurrentPhase(phase - 1);
    }
}
