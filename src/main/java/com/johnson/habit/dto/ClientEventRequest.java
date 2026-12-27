package com.johnson.habit.dto;

import com.johnson.habit.entity.enums.EventType;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ClientEventRequest(@NotNull EventType type, UUID subjectId) {
}
