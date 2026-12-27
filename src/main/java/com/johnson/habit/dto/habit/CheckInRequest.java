package com.johnson.habit.dto.habit;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.UUID;

@Data
public class CheckInRequest {
    @NotNull
    private UUID habitId;
    /** The user did the small version. Recorded as that, not as a full session. */
    private boolean minimum;
}
