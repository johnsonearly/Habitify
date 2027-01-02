package com.johnson.habit.service.email;

import java.time.LocalDate;
import java.util.UUID;

public record SquadGoalUndone(UUID groupId, LocalDate week) {
}
