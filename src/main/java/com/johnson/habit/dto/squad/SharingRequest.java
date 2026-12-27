package com.johnson.habit.dto.squad;

import lombok.Data;

@Data
public class SharingRequest {
    /** The habit's title. Without it the squad only sees what kind of habit it is. */
    private boolean shareTitle;
    /** Sessions as they're done, and the last seven days. */
    private boolean shareProgress;
    /** Every 10th, 25th, 50th... session. */
    private boolean shareMilestones;
}
