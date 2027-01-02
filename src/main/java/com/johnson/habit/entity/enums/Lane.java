package com.johnson.habit.entity.enums;

/** Who someone is ranked with in an event. Wider than the habit categories, so a lane has people in it. */
public enum Lane {
    FITNESS, LEARNING, PRODUCTIVITY, GROWTH, WELLNESS;

    /** A suggestion for a habit. People choose for themselves. */
    public static Lane of(HabitCategory category) {
        if (category == null) return GROWTH;
        return switch (category) {
            case HEALTH_FITNESS, NUTRITION -> FITNESS;
            case LEARNING_EDUCATION, CREATIVITY -> LEARNING;
            case PRODUCTIVITY, FINANCE -> PRODUCTIVITY;
            case MENTAL_WELLNESS, ADDICTION_AND_RECOVERY -> WELLNESS;
            case RELATIONSHIPS, SPIRITUALITY, LIFESTYLE, GENERAL -> GROWTH;
        };
    }
}
