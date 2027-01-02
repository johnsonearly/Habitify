package com.johnson.habit.dto.email;

import com.johnson.habit.entity.enums.EmailKind;

/**
 * The same choices for someone who came from a link in an email and may not be signed in, so with as little as possible.
 *
 * @param email   only read, and mostly hidden: j***@example.com
 * @param about   only read: what the email they came from belongs to
 * @param canAgree only read: whether achievements and squad emails can be switched on yet
 * @param notMine only written: this isn't their account, so nothing is sent to the address again
 */
public record EmailLinkDTO(String email, EmailKind.Group about, Boolean blocked, Boolean canAgree, Boolean eventUpdates,
                           Boolean weeklySummary, Boolean reminders, Boolean achievements, Boolean squad, Boolean notMine) {
}
