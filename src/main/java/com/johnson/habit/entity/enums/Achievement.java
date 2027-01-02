package com.johnson.habit.entity.enums;

import lombok.Getter;

/**
 * The things worth remembering. All of them come from doing planned sessions (see service/Achievements); none from
 * opening the app or joining a squad. Stored by name, so rename with a migration.
 */
@Getter
public enum Achievement {
    FIRST_STEP("First Step", "Check in for the first time."),
    FINDING_YOUR_RHYTHM("Finding Your Rhythm", "Show up on 3 different days."),
    BACK_ON_TRACK("Back on Track", "Return to a habit after a day you missed."),
    FULL_WEEK("Full Week", "Do one habit every time you planned it in a week, at least 3 times."),
    SHOWING_UP("Showing Up", "Complete 10 full sessions."),
    CONSISTENCY_BUILDER("Consistency Builder", "Complete 25 full sessions.");

    private final String title;
    private final String condition;

    Achievement(String title, String condition) {
        this.title = title;
        this.condition = condition;
    }
}
