package com.johnson.habit.dto.event;

import com.johnson.habit.dto.reward.AchievementDTO;
import com.johnson.habit.entity.enums.AvatarItem;
import com.johnson.habit.entity.enums.AvatarItem.Slot;
import com.johnson.habit.entity.enums.Quest;

import java.util.List;
import java.util.Map;

/**
 * What one check-in meant for an event. {@code completed} only when this check-in finished it, and {@code quests},
 * {@code unlocked} and {@code achievements} are only what it brought. The quests' XP is part of the reward's total.
 * {@code newStage} is null unless the avatar evolved, and {@code look} is what it has on now.
 */
public record EventNewsDTO(String id, String theme, String name, int done, int target, boolean completed, List<Won> quests,
                           Integer newStage, Map<Slot, AvatarItem> look, List<AvatarItem> unlocked,
                           List<AchievementDTO> achievements) {
    public record Won(Quest quest, int xp) {
    }
}
