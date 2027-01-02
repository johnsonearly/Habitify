package com.johnson.habit.dto.email;

/** Who emails come from, as it has to be shown next to the question whether someone wants them. Nulls when it isn't set. */
public record EmailSenderDTO(String name, String postalAddress, String contact, boolean canAgree) {
}
