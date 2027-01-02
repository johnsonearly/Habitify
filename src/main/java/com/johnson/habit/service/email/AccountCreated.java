package com.johnson.habit.service.email;

import com.johnson.habit.entity.enums.ConsentSource;

import java.util.UUID;

/** @param emailUpdates whether they ticked the box for emails about achievements and their squad, @param source where that box was */
public record AccountCreated(UUID userId, boolean emailUpdates, ConsentSource source) {
}
