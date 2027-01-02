package com.johnson.habit.entity.enums;

/**
 * The quests an event can offer. They come down to checking in on the habits someone plays with, or looking back on
 * them. What each is worth is set per event in application.properties; one that isn't listed there isn't part of it.
 */
public enum Quest {
    /** Any planned session today, small versions included. */
    SHOW_UP(Every.DAY),
    /** Everything planned today, or with a single habit the full session instead of the small version. */
    ALL_IN(Every.DAY),
    /** Picking a habit back up after a missed day. */
    COMEBACK(Every.DAY),
    /** Showing up on about 80% of the week's planned days. */
    GOOD_WEEK(Every.WEEK),
    /** Saving the weekly reflection. */
    REFLECT(Every.WEEK),
    /** The first five days. */
    FIRST_FIVE(Every.EVENT),
    /** Half of the days it takes. */
    HALFWAY(Every.EVENT),
    /** All of the days it takes. Comes with the badge. */
    FINISH(Every.EVENT);

    /** How often it can be completed. Weeks are the event's own: seven days from its start. */
    public enum Every { DAY, WEEK, EVENT }

    private final Every every;

    Quest(Every every) {
        this.every = every;
    }

    public Every every() {
        return every;
    }

    public boolean isDaily() {
        return every == Every.DAY;
    }
}
