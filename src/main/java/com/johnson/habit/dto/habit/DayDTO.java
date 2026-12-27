package com.johnson.habit.dto.habit;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDate;

@Data
@AllArgsConstructor
public class DayDTO {
    public enum State {
        REST,           // nothing planned
        UPCOMING,       // planned, today or later, nothing recorded yet
        PAUSED,         // inside a break
        COMPLETED,
        MINIMUM,        // did the small version
        SKIPPED,
        RESCHEDULED,
        NO_RECORD       // planned, in the past, nothing recorded
    }

    private LocalDate date;
    private State state;
}
