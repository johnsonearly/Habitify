package com.johnson.habit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param login a username or an email address */
public record ForgotPasswordRequest(@NotBlank @Size(max = 254) String login) {
}
