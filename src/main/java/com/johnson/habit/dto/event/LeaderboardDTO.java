package com.johnson.habit.dto.event;

import com.johnson.habit.entity.enums.AvatarItem;
import com.johnson.habit.entity.enums.AvatarItem.Slot;
import com.johnson.habit.entity.enums.EventAchievement;
import com.johnson.habit.entity.enums.Lane;

import java.util.List;
import java.util.Map;

/**
 * One lane, for people who are in the event. It has what they see of each other and nothing else: no usernames,
 * habits or dates. {@code players} is everyone in the lane, {@code ranked} the ones with enough sessions behind them.
 */
public record LeaderboardDTO(Lane lane, int players, int ranked, boolean isFinal, int page, int pages,
                             List<Entry> entries, Me me) {
    public record Entry(int rank, boolean you, String name, int stage, Map<Slot, AvatarItem> look, double percent,
                        int completed, int counted, int xp, List<EventAchievement> achievements) {
    }

    /** Only in someone's own lane. {@code rank} and {@code toNext} (in points) are null when there is none. */
    public record Me(Integer rank, Double percent, int completed, int counted, int toRank, Double toNext) {
    }
}
