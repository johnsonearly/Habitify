package com.johnson.habit.dto.notification;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** What the browser hands over after the user allows notifications. */
public record PushSubscriptionRequest(
        @NotBlank @Size(max = 1000) String endpoint,
        @NotBlank @Size(max = 200) String p256dh,
        @NotBlank @Size(max = 100) String auth) {
}
