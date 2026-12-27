package com.johnson.habit.service;

import com.johnson.habit.dto.GoalProfileDTO;
import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.response.SuccessResponse;

import java.time.LocalDate;

public interface AIHabitGenerationService {
    SuccessResponse<HabitDTO> generateHabitForUser(String token, GoalProfileDTO profile, LocalDate today);
}
