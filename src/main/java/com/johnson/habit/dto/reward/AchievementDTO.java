package com.johnson.habit.dto.reward;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDate;

@Data
@AllArgsConstructor
public class AchievementDTO {
    /** An Achievement, or the id of an event someone finished. */
    private String id;
    private String title;
    /** What it takes, in words. */
    private String condition;
    /** Null until it's earned. */
    private LocalDate earnedOn;
    /** How far along, for those that count something. Both null otherwise. */
    private Integer done;
    private Integer goal;
    /** The look of the event it was for. Null for the others. */
    private String theme;
}
