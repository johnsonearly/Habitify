package com.johnson.habit.service;

import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.dto.dashboard.DashboardStatsDTO;
import com.johnson.habit.dto.habit.*;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.response.SuccessResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Every method works on the signed-in user's own habits. {@code today} is the user's local date. */
public interface HabitService {
    SuccessResponse<HabitDTO> createHabit(String username, HabitPlanRequest plan, LocalDate today);
    /** Saves a drafted habit (title, description, category, stages) for the user. {@code plan} may be null. */
    HabitDTO saveGeneratedHabit(String username, Habit habit, HabitPlanRequest plan, LocalDate today);
    SuccessResponse<HabitDTO> updateHabit(String username, UUID habitId, HabitPlanRequest plan, LocalDate today);
    SuccessResponse<HabitDTO> archiveHabit(String username, UUID habitId, LocalDate today);
    SuccessResponse<Void> deleteHabit(String username, UUID habitId, LocalDate today);
    SuccessResponse<HabitDTO> pause(String username, UUID habitId, LocalDate today);
    SuccessResponse<HabitDTO> resume(String username, UUID habitId, LocalDate today);
    SuccessResponse<HabitDTO> getHabit(String username, UUID habitId, LocalDate today);
    SuccessResponse<HabitProgressDTO> getProgress(String username, UUID habitId, LocalDate today);
    SuccessResponse<HabitDTO> checkInToHabit(String username, CheckInRequest request, LocalDate today);
    /** Takes back today's check-in: the record, its XP, streak, stage and what was announced because of it. */
    SuccessResponse<HabitDTO> undoCheckIn(String username, UUID habitId, LocalDate today);
    SuccessResponse<HabitDTO> skip(String username, UUID habitId, SkipRequest request, LocalDate today);
    SuccessResponse<HabitDTO> reschedule(String username, UUID habitId, RescheduleRequest request, LocalDate today);
    SuccessResponse<List<HabitDTO>> getActiveHabits(String username, LocalDate today);
    SuccessResponse<DashboardStatsDTO> getDashboardStats(String username, LocalDate today);
}
