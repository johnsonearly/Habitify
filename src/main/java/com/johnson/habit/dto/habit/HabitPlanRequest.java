package com.johnson.habit.dto.habit;

import com.johnson.habit.dto.squad.SharingRequest;
import java.time.LocalTime;
import com.johnson.habit.entity.enums.HabitCategory;
import com.johnson.habit.entity.enums.PreferredTime;
import jakarta.validation.constraints.*;
import lombok.Data;

import java.time.DayOfWeek;
import java.util.Set;

/** What the user fills in when creating or editing a habit. Only the action and the days are required. */
@Data
public class HabitPlanRequest {
    @NotBlank
    @Size(max = 100)
    private String title;

    /** 0 when the habit has no duration. */
    @Min(0)
    @Max(600)
    private int targetMinutes;

    @NotEmpty
    private Set<@NotNull DayOfWeek> scheduledDays;

    private PreferredTime preferredTime;

    @Size(max = 120)
    private String cue;

    @Size(max = 80)
    private String location;

    /** The small version for difficult days. */
    @Size(max = 160)
    private String minimumAction;

    /** What to do when the plan itself doesn't fit, e.g. another time of day. */
    @Size(max = 160)
    private String backupPlan;

    /** What the user hopes to get out of it. */
    @Size(max = 300)
    private String description;

    /** Exact time, "HH:mm". When set, it decides preferredTime. */
    private LocalTime plannedAt;

    /** Remind this long before plannedAt; 0 is at the time. Null means no reminder. */
    @Min(0)
    @Max(120)
    private Integer reminderMinutesBefore;

    private HabitCategory category;

    /** Only read on creation. Squads are opt-in, so leaving this out means "just me". */
    private boolean joinSquad;
    /** What the squad may see. Only read together with joinSquad. */
    private SharingRequest sharing;
}
