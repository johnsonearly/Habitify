package com.johnson.habit.dto.habit;

import com.johnson.habit.entity.enums.SquadFeeling;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

@Data
public class WeeklyReflectionRequest {
    @NotNull
    private LocalDate weekStart;
    @Size(max = 160)
    private String focus;
    private SquadFeeling squadFeeling;
}
