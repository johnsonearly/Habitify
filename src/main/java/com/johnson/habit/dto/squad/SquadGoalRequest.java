package com.johnson.habit.dto.squad;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Null clears that part. */
@Data
public class SquadGoalRequest {
    @Size(max = 120)
    private String intention;
    @Min(1)
    @Max(100)
    private Integer target;
}
