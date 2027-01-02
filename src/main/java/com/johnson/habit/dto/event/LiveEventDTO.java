package com.johnson.habit.dto.event;

import com.johnson.habit.dto.reward.AchievementDTO;
import com.johnson.habit.entity.enums.AvatarItem;
import com.johnson.habit.entity.enums.AvatarItem.Slot;
import com.johnson.habit.entity.enums.EventAchievement;
import com.johnson.habit.entity.enums.Lane;
import com.johnson.habit.entity.enums.Quest;
import com.johnson.habit.service.LiveEvents;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** An event, and the signed-in user's own place in it. */
@Data
@AllArgsConstructor
public class LiveEventDTO {
    private String id;
    private String theme;
    private String name;
    private String description;
    private int days;
    private LocalDate startsOn;
    /** The last day that counts. */
    private LocalDate endsOn;
    /** From when people can join, and until when. */
    private LocalDate opensOn;
    private LocalDate lastJoinDay;
    private LiveEvents.Status status;
    private List<Offer> quests;
    /** How it went for everyone together. Null until it's over. */
    private Results results;
    /** Null unless they are in, and always null for visitors. */
    private Participation participation;

    /** ENDED is for someone whose event is over before they got there. */
    public enum Status { UNDER_WAY, COMPLETED, ENDED }

    public record Offer(Quest quest, int xp) {
    }

    public record Results(long players, long daysShownUp, long finished) {
    }

    @Data
    @AllArgsConstructor
    public static class Participation {
        private Status status;
        private LocalDate joinedOn;
        private LocalDate completedOn;
        private Lane lane;
        /** Their habits in the event that are still going. */
        private List<UUID> habitIds;
        /** What others see them as, and whether that is their own first name. */
        private String displayName;
        private boolean showName;
        /** Whether the habits and the lane can still be changed, and whether they need another habit to go on. */
        private boolean canChoose;
        private boolean needsHabit;
        /** Days it takes, and days they showed up so far. */
        private int target;
        private int done;
        /** Days they can still add, today included. */
        private int remaining;
        private Score score;
        private List<Day> calendar;
        /** Today's quests. Empty unless the event is on. */
        private List<Progress> today;
        /** This week's. Null in the days after the last whole week. */
        private Week week;
        private List<Progress> journey;
        private List<AchievementDTO> achievements;
        private Avatar avatar;
        private int questsCompleted;
        private int xpEarned;
        private String feedback;
    }

    /** {@code percent} is null until the first session counts. {@code toRank} is how many more it takes to be ranked. */
    public record Score(int completed, int counted, Double percent, int toRank) {
    }

    public record Week(int number, LocalDate endsOn, List<Progress> quests) {
    }

    /** {@code xp} is what it brought once completed, and what it's worth before that. */
    public record Progress(Quest quest, int done, int goal, int xp, boolean completed) {
    }

    /** {@code stageGoals} are the days each stage takes. */
    public record Avatar(int stage, List<Integer> stageGoals, Map<Slot, AvatarItem> look, List<Item> items) {
    }

    /** It comes with a stage, or with an achievement and then {@code stage} is 0. */
    public record Item(AvatarItem id, Slot slot, boolean unlocked, int stage, EventAchievement achievement) {
    }

    public record Day(LocalDate date, DayState state) {
    }

    /** REST is a day without anything planned: nothing was asked, so nothing was missed. */
    public enum DayState { BEFORE, SHOWED_UP, MISSED, REST, TODAY, AHEAD }
}
