package com.johnson.habit.dto.reward;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDate;

/** This week's personal challenge, worked out from the user's own plan. */
@Data
@AllArgsConstructor
public class ChallengeDTO {
    private LocalDate weekStart;
    /** The Sunday it ends on. */
    private LocalDate endsOn;
    /** Set when only one habit is involved, so the challenge can name it. */
    private String habitTitle;
    /** Sessions to do out of {@code planned}. Always leaves some room when there are more than two. */
    private int target;
    private int planned;
    /** Full sessions and small versions this week. */
    private int done;
    /** Planned sessions that can still be done this week, today included. */
    private int remaining;
    private boolean completed;
}
