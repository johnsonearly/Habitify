package com.johnson.habit.entity.enums;

public enum CheckInStatus {
    COMPLETED,      // the full session
    MINIMUM,        // the small version, for a difficult day. Never counted as a full session
    SKIPPED,        // the user told us they didn't do it
    RESCHEDULED     // moved to CheckIn.rescheduledTo
}
