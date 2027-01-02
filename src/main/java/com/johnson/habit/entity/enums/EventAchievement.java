package com.johnson.habit.entity.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** What can be achieved within an event. None of them asks for perfect attendance. The rules are in EventProgress. */
@Getter
@RequiredArgsConstructor
public enum EventAchievement {
    FIRST_QUEST("First quest", "Complete your first quest."),
    FIRST_FIVE("First five", "Show up on 5 days."),
    SEVEN_DAYS("Seven days in", "Show up on 7 days. They don't have to be in a row."),
    BACK_ON_TRACK("Back on track", "Pick a habit back up after a missed day."),
    CONSISTENCY_BUILDER("Consistency builder", "Complete the weekly quest 3 times."),
    FINISHER("Finisher", "Reach your goal for the event."),
    MONTH_OF_SHOWING_UP("Month of showing up", "Reach your goal, and show up at least once in every week.");

    private final String title;
    private final String condition;
}
