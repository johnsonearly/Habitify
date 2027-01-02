package com.johnson.habit.dto.email;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.johnson.habit.entity.enums.ReminderFrequency;

import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;

/**
 * Which emails the signed-in user wants. When saving, whatever is left out stays as it is.
 *
 * @param email           only read: where they go
 * @param available       only read: false while the server isn't set up to send emails
 * @param blocked         only read: nothing is sent to this address any more, because it bounced or was reported
 * @param confirmed       only read: whether they showed that this address is theirs
 * @param canAgree        only read: whether achievements and squad emails can be switched on yet
 * @param reminderHabits  empty for all of them
 */
public record EmailPreferencesDTO(String email, Boolean available, Boolean blocked, Boolean confirmed, Boolean canAgree,
                                  Boolean eventUpdates, Boolean weeklySummary, Boolean reminders, Boolean achievements, Boolean squad,
                                  @JsonFormat(pattern = "HH:mm") LocalTime reminderTime,
                                  String timezone, ReminderFrequency reminderFrequency, Set<UUID> reminderHabits) {
}
