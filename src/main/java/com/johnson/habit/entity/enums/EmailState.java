package com.johnson.habit.entity.enums;

/**
 * ACCEPTED only means the provider took it. DELIVERED, BOUNCED and COMPLAINED are what it told us afterwards. BLOCKED was
 * never tried, because something it needs isn't set up.
 */
public enum EmailState {
    QUEUED, SENDING, ACCEPTED, DELIVERED, BOUNCED, COMPLAINED, FAILED, CANCELLED, BLOCKED
}
