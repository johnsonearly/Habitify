package com.johnson.habit.dto.notification;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.DayOfWeek;
import java.time.LocalTime;

/** Sent both ways. {@code timezone} and {@code pushPublicKey} are only read by the client. */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class NotificationPreferencesDTO {
    private boolean habitReminders;
    private boolean missedSessions;
    private boolean progress;
    private boolean weeklyReview;
    private boolean squad;
    @NotNull
    private DayOfWeek reviewDay;
    @NotNull
    @JsonFormat(pattern = "HH:mm")
    private LocalTime reviewTime;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime quietFrom;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime quietTo;
    private String timezone;
    /** Null when the server has no push keys, so the client can say so. */
    private String pushPublicKey;
}
