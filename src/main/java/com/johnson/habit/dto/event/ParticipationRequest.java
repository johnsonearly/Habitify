package com.johnson.habit.dto.event;

import com.johnson.habit.entity.enums.Lane;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** What someone joins with. When changing it later, what is left out stays as it is. */
public record ParticipationRequest(@Size(min = 1, max = 3) List<UUID> habitIds, Lane lane, Boolean showName) {
}
