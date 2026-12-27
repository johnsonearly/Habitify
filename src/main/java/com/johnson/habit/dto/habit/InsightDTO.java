package com.johnson.habit.dto.habit;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.UUID;

/** Something the records show, plus an optional next step. Written from counts, never guessed. */
@Data
@AllArgsConstructor
public class InsightDTO {
    public enum Kind {
        FACT,       // simply what was recorded
        PATTERN     // seen often enough to be worth a look; it may still be chance
    }

    private Kind kind;
    private String text;
    /** A question or idea, or null. */
    private String suggestion;
    private UUID habitId;
    /** The part of the plan the suggestion is about: duration, time, cue, minimum. Null when there's nothing to change. */
    private String planField;
}
