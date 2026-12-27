package com.johnson.habit.service;

import java.util.Set;

/** Session counts worth pointing out. */
public final class SessionMilestones {
    private static final Set<Integer> COUNTS = Set.of(10, 25, 50, 100, 250, 500);

    private SessionMilestones() {
    }

    public static boolean isMilestone(int sessions) {
        return COUNTS.contains(sessions);
    }
}
