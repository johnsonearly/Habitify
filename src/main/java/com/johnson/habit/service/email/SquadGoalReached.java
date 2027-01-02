package com.johnson.habit.service.email;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** @param squad its name, which someone typed in, @param week the Monday it began */
public record SquadGoalReached(UUID groupId, String squad, int sessions, LocalDate week, List<UUID> memberIds) {
}
