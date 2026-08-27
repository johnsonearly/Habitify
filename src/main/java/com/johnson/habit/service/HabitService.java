package com.johnson.habit.service;

import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.dto.dashboard.DashboardStatsDTO;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.response.SuccessResponse;

import java.util.List;
import java.util.UUID;

public interface HabitService {
    SuccessResponse<Habit> createHabit(Habit habit);
    void deleteHabit(UUID id);
    SuccessResponse<Habit> updateHabit(Habit habit);
    SuccessResponse<Habit> getHabit(UUID id);
    String checkInToHabit(UUID habitId);

    SuccessResponse<List<HabitDTO>> getActiveHabits(String token);

    SuccessResponse<DashboardStatsDTO> getDashboardStats(String token);
}
