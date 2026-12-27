package com.johnson.habit.dto.habit;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDate;

@Data
@AllArgsConstructor
public class WeekDTO {
    private LocalDate weekStart;
    private ProgressCountDTO progress;
}
