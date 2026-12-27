package com.johnson.habit.dto.habit;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Planned opportunities in a period and what the records say about them.
 * planned - completed - minimum - skipped = days with no record, which we never relabel as skipped.
 * Rest days, breaks and moved sessions aren't in planned. A moved session counts on its new day.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProgressCountDTO {
    private int planned;
    /** Full sessions only. */
    private int completed;
    /** Small versions. Shown next to completed, never added to it. */
    private int minimum;
    private int skipped;
    private int rescheduled;

    public ProgressCountDTO plus(ProgressCountDTO other) {
        return new ProgressCountDTO(planned + other.planned, completed + other.completed, minimum + other.minimum,
                skipped + other.skipped, rescheduled + other.rescheduled);
    }
}
