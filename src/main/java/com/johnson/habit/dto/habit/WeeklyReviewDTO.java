package com.johnson.habit.dto.habit;

import com.johnson.habit.entity.enums.MissReason;
import com.johnson.habit.entity.enums.SquadFeeling;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Data
public class WeeklyReviewDTO {
    public enum AdjustmentKind { MOVED, PAUSED, DAYS_CHANGED, PLAN_CHANGED }

    public record HabitWeek(UUID habitId, String title, ProgressCountDTO progress) {
    }

    public record ReasonCount(MissReason reason, int count) {
    }

    public record Adjustment(UUID habitId, String title, AdjustmentKind kind) {
    }

    private LocalDate weekStart;
    private LocalDate weekEnd;
    private ProgressCountDTO total;
    /** Only habits that had something planned. Best completion rate first. */
    private List<HabitWeek> habits;
    /** Title of the most consistent habit, when one stands out. */
    private String mostConsistent;
    private List<ReasonCount> reasons;
    private List<Adjustment> adjustments;
    private List<InsightDTO> insights;
    private String suggestedFocus;

    // What the user saved, if anything
    private boolean completed;
    private String focus;
    private SquadFeeling squadFeeling;
    /** Only people in a squad are asked how it feels. */
    private boolean inSquad;
}
