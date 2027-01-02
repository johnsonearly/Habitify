package com.johnson.habit.service;

import com.johnson.habit.entity.enums.CheckInStatus;

import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/** The one progression rule: check-ins earn XP, and the level is worked out from XP. Nothing else is stored. */
public final class Progression {
    public static final int XP_PER_SESSION = 10;
    /** A small version keeps things going but isn't the full session. Finishing the full one later adds the rest. */
    public static final int XP_PER_SMALL_VERSION = 5;
    public static final int XP_PER_LEVEL = 100;

    /** What a level is called, from that level until the next one named here. */
    private static final NavigableMap<Integer, String> NAMES = new TreeMap<>(Map.of(
            1, "Getting started",
            2, "Finding your feet",
            3, "Building momentum",
            4, "Settling in",
            5, "In your stride",
            10, "Hard to stop",
            20, "Second nature"));

    private Progression() {
    }

    /** What a day is worth. {@code status} is null when nothing is recorded. */
    public static int xpFor(CheckInStatus status) {
        if (status == CheckInStatus.COMPLETED) return XP_PER_SESSION;
        return status == CheckInStatus.MINIMUM ? XP_PER_SMALL_VERSION : 0;
    }

    /** Everyone starts at level 1. */
    public static int level(int xp) {
        return xp / XP_PER_LEVEL + 1;
    }

    public static String levelName(int level) {
        return NAMES.floorEntry(level).getValue();
    }
}
