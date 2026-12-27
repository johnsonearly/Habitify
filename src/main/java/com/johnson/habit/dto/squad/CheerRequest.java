package com.johnson.habit.dto.squad;

import com.johnson.habit.entity.enums.Cheer;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.UUID;

@Data
public class CheerRequest {
    /** Id of an item in the squad's activity. */
    @NotNull
    private UUID activityId;
    /** Null takes the reaction back. */
    private Cheer cheer;
}
