package com.johnson.habit.dto;

/**
 * What Google doesn't tell us.
 *
 * @param dateOfBirth  checked by MinimumAge
 * @param emailUpdates they ticked the box for emails about achievements and their squad, which starts out empty. Left out means no.
 */
public record GoogleSignUpRequest(String dateOfBirth, Boolean emailUpdates) {
}
