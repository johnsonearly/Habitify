package com.johnson.habit.service.email;

import java.time.LocalDate;
import java.util.UUID;

public record EventJoined(UUID userId, String eventId, LocalDate today) {
}
