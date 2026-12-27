package com.johnson.habit.dto;

import com.johnson.habit.entity.enums.Gender;
import com.johnson.habit.entity.enums.GoalType;
import com.johnson.habit.entity.enums.PersonalitySignal;
import com.johnson.habit.dto.habit.HabitPlanRequest;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.validation.Valid;
import lombok.Data;

@Data
public class GoalProfileDTO {
    private String rawGoalDescription;

//    private int hoursPerDayAvailable;
    private Gender gender;
    private int age;

    /** The plan the user filled in. When present, only the stages are drafted for them. */
    @Valid
    private HabitPlanRequest plan;
}
