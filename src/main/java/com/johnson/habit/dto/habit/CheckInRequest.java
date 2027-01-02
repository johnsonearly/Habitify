package com.johnson.habit.dto.habit;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

@Data
public class CheckInRequest {
    @NotNull
    private UUID habitId;
    /** The user did the small version. Recorded as that, not as a full session. */
    private boolean minimum;
    /**
     * The day the user tapped, for check-ins that waited for a connection. Only today can be recorded, so one
     * that arrives after midnight is refused instead of landing on the wrong day. Null means now.
     */
    private LocalDate date;
}
