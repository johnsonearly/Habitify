package com.johnson.habit.dto.notification;

import jakarta.validation.constraints.NotBlank;

public record PushEndpoint(@NotBlank String endpoint) {
}
