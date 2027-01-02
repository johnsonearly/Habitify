package com.johnson.habit.service.email;

import java.util.UUID;

/** Something about how to get into an account changed, which its owner should hear about. */
public record AccountChanged(UUID userId, What what) {
    public enum What { PASSWORD_CHANGED, GOOGLE_CONNECTED }
}
