package com.johnson.habit.dto.reward;

import com.johnson.habit.dto.event.EventNewsDTO;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/** What one check-in brought. Everything here is already saved. */
@Data
@AllArgsConstructor
public class RewardDTO {
    /** All of it: the check-in and the quests it completed. */
    private int xp;
    /** The new level, only when this check-in reached it. */
    private Integer newLevel;
    private String newLevelName;
    /** Earned by this check-in. */
    private List<AchievementDTO> achievements;
    private boolean challengeCompleted;
    /** Null when the user isn't in an event right now. */
    private EventNewsDTO event;
}
