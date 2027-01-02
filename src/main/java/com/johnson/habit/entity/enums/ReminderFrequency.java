package com.johnson.habit.entity.enums;

import java.time.DayOfWeek;

/** On which days a reminder email may come. It only comes when something is planned that day and not done yet. */
public enum ReminderFrequency {
    EVERY_DAY, WEEKDAYS, TWICE_A_WEEK;

    public boolean covers(DayOfWeek day) {
        return switch (this) {
            case EVERY_DAY -> true;
            case WEEKDAYS -> day.getValue() <= 5;
            case TWICE_A_WEEK -> day == DayOfWeek.MONDAY || day == DayOfWeek.THURSDAY;
        };
    }
}
