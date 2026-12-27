package com.johnson.habit.dto.habit;

import com.johnson.habit.entity.enums.MissReason;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDate;

@Data
public class RescheduleRequest {
    @NotNull
    private LocalDate date;
    @NotNull
    private LocalDate to;
    private MissReason reason;
}
