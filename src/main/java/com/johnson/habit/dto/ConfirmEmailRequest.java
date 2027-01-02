package com.johnson.habit.dto;

/** @param token from the link in the email */
public record ConfirmEmailRequest(String token) {
}
