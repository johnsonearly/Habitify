package com.johnson.habit.service;

import com.johnson.habit.entity.EventHabit;
import com.johnson.habit.entity.EventParticipation;
import com.johnson.habit.entity.EventQuest;
import com.johnson.habit.entity.enums.AvatarItem;
import com.johnson.habit.entity.enums.AvatarItem.Slot;
import com.johnson.habit.entity.enums.EventAchievement;
import com.johnson.habit.entity.enums.Quest;
import com.johnson.habit.service.HabitCalendar.Tally;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Stream;

/**
 * Where someone stands in an event: their avatar, achievements and score. All of it follows from the quests that were
 * saved and the records of their habits, so there is nothing to claim and nothing that could be given twice.
 * The scoring rules are explained in docs/EVENTS.md.
 */
public final class EventProgress {
    public static final int STAGES = 5;
    /** What part of the goal each stage takes, in percent. The goal follows someone's own plan, so every plan can get there. */
    private static final int[] STAGE_AT = {0, 10, 35, 65, 100};
    /** Nobody is ranked on fewer sessions than this, unless they planned fewer. */
    static final int MIN_RANKED_SESSIONS = 4;
    private static final int GOOD_WEEKS = 3;
    private static final int MONTH_WEEKS = 4;
    private static final String NOTHING = "NONE";

    private final EventParticipation participation;
    private final LiveEvents.Definition event;
    private final SortedSet<LocalDate> days = new TreeSet<>();

    public EventProgress(EventParticipation participation, LiveEvents.Definition event) {
        this.participation = participation;
        this.event = event;
        participation.getQuests().stream().filter(quest -> quest.getQuest() == Quest.SHOW_UP)
                .forEach(quest -> days.add(quest.getEarnedOn()));
    }

    /** The days they showed up. Each one is saved, so nothing that happens to a habit changes it. */
    public SortedSet<LocalDate> days() {
        return days;
    }

    public int xp() {
        return participation.getQuests().stream().mapToInt(EventQuest::getXp).sum();
    }

    /* ---------- The avatar ---------- */

    /** Days each stage takes. */
    public List<Integer> stageGoals() {
        return Arrays.stream(STAGE_AT).map(percent -> Math.ceilDiv(participation.getTarget() * percent, 100)).boxed().toList();
    }

    /** From 1. Only ever goes up, except when today's check-in is undone. */
    public int stage() {
        return stageAfter(days.size());
    }

    /** The stage that so many days of showing up bring. */
    public int stageAfter(int shownUp) {
        List<Integer> goals = stageGoals();
        int stage = 1;
        while (stage < STAGES && shownUp >= goals.get(stage)) stage++;
        return stage;
    }

    public Set<AvatarItem> unlocked() {
        int stage = stage();
        Set<EventAchievement> achieved = achievements().keySet();
        Set<AvatarItem> unlocked = EnumSet.noneOf(AvatarItem.class);
        for (AvatarItem item : AvatarItem.values()) {
            if (item.achievement() == null ? item.stage() <= stage : achieved.contains(item.achievement())) unlocked.add(item);
        }
        return unlocked;
    }

    /** What they have on: what they chose, and where they didn't, what came with the latest stage. */
    public Map<Slot, AvatarItem> look() {
        Set<AvatarItem> unlocked = unlocked();
        Map<Slot, AvatarItem> look = new EnumMap<>(Slot.class);
        for (AvatarItem item : unlocked) {
            if (item.stage() > 0 && !(item.slot().isRequired() && look.containsKey(item.slot()) && item.stage() == 1)) {
                look.put(item.slot(), item);
            }
        }
        participation.getAvatar().forEach((slot, chosen) -> {
            if (chosen.equals(NOTHING)) look.remove(Slot.valueOf(slot));
            else unlocked.stream().filter(item -> item.name().equals(chosen)).findFirst().ifPresent(item -> look.put(item.slot(), item));
        });
        return look;
    }

    /* ---------- Achievements ---------- */

    /** The ones this event is long enough for. */
    public List<EventAchievement> possible() {
        return Arrays.stream(EventAchievement.values()).filter(achievement -> switch (achievement) {
            case SEVEN_DAYS -> event.getDays() > 7;
            case CONSISTENCY_BUILDER -> event.wholeWeeks() >= GOOD_WEEKS && event.getQuests().containsKey(Quest.GOOD_WEEK);
            case MONTH_OF_SHOWING_UP -> event.wholeWeeks() >= MONTH_WEEKS;
            case BACK_ON_TRACK -> event.getQuests().containsKey(Quest.COMEBACK);
            default -> true;
        }).toList();
    }

    /** What they achieved, and when. */
    public Map<EventAchievement, LocalDate> achievements() {
        Map<EventAchievement, LocalDate> achieved = new EnumMap<>(EventAchievement.class);
        for (EventAchievement achievement : possible()) {
            LocalDate on = switch (achievement) {
                case FIRST_QUEST -> nth(participation.getQuests().stream().map(EventQuest::getEarnedOn), 1);
                case FIRST_FIVE -> nth(days.stream(), 5);
                case SEVEN_DAYS -> nth(days.stream(), 7);
                case BACK_ON_TRACK -> nth(earned(Quest.COMEBACK), 1);
                case CONSISTENCY_BUILDER -> nth(earned(Quest.GOOD_WEEK), GOOD_WEEKS);
                case FINISHER -> participation.getCompletedOn();
                case MONTH_OF_SHOWING_UP -> monthOn();
            };
            if (on != null) achieved.put(achievement, on);
        }
        return achieved;
    }

    /** {done, goal} for the ones that count something, or null. */
    public int[] progress(EventAchievement achievement) {
        return switch (achievement) {
            case FIRST_FIVE -> new int[]{Math.min(days.size(), 5), 5};
            case SEVEN_DAYS -> new int[]{Math.min(days.size(), 7), 7};
            case CONSISTENCY_BUILDER -> new int[]{(int) Math.min(earned(Quest.GOOD_WEEK).count(), GOOD_WEEKS), GOOD_WEEKS};
            case FINISHER -> new int[]{Math.min(days.size(), participation.getTarget()), participation.getTarget()};
            case MONTH_OF_SHOWING_UP -> new int[]{(int) weeksShownUp().count(), event.wholeWeeks()};
            default -> null;
        };
    }

    private Stream<LocalDate> earned(Quest quest) {
        return participation.getQuests().stream().filter(done -> done.getQuest() == quest).map(EventQuest::getEarnedOn);
    }

    private static LocalDate nth(Stream<LocalDate> dates, int n) {
        return dates.sorted().skip(n - 1L).findFirst().orElse(null);
    }

    /** The first day they showed up in each whole week. */
    private Stream<LocalDate> weeksShownUp() {
        Set<Integer> seen = new HashSet<>();
        return days.stream().filter(day -> event.week(day) <= event.wholeWeeks()).filter(day -> seen.add(event.week(day)));
    }

    private LocalDate monthOn() {
        LocalDate everyWeek = nth(weeksShownUp(), event.wholeWeeks());
        LocalDate finished = participation.getCompletedOn();
        if (everyWeek == null || finished == null) return null;
        return everyWeek.isAfter(finished) ? everyWeek : finished;
    }

    /* ---------- The score ---------- */

    /** The first day that isn't over yet somewhere. A miss counts from then on, so everyone sees the same ranking. */
    public static LocalDate settled(LocalDate today) {
        LocalDate everywhere = LocalDate.now(ZoneOffset.ofHours(-12));
        return today.isBefore(everywhere) ? today : everywhere;
    }

    /** From when sessions count. */
    public LocalDate from() {
        return participation.getJoinedOn().isBefore(event.getStartsOn()) ? event.getStartsOn() : participation.getJoinedOn();
    }

    /** @param calendars of their habits, by id. A deleted habit isn't among them. */
    public Tally tally(Map<UUID, HabitCalendar> calendars, LocalDate settled) {
        Tally all = new Tally(0, 0);
        for (EventHabit habit : participation.getHabits()) {
            HabitCalendar calendar = calendars.get(habit.getHabitId());
            if (habit.getKeptCounted() != null) all = all.plus(new Tally(habit.getKeptDone(), habit.getKeptCounted()));
            else if (calendar != null) all = all.plus(tally(habit, calendar, settled));
        }
        return all;
    }

    Tally tally(EventHabit habit, HabitCalendar calendar, LocalDate settled) {
        LocalDate first = habit.getAddedOn().isBefore(from()) ? from() : habit.getAddedOn();
        return calendar.tally(first, event.endsOn(), settled);
    }

    /**
     * Sessions it takes to be ranked at this point: a few to begin with, and then half of the pace they planned when
     * they joined. So nobody wins by stopping after a good start, and a long break doesn't hurt a score either.
     */
    public int neededToRank(LocalDate settled) {
        LocalDate until = settled.isAfter(event.endsOn()) ? event.endsOn().plusDays(1) : settled;
        long over = Math.max(0, ChronoUnit.DAYS.between(from(), until));
        int pace = (int) Math.ceilDiv(participation.getPlannedSessions() * over, 2L * Math.max(1, participation.getPlannedDays()));
        return Math.max(Math.min(MIN_RANKED_SESSIONS, Math.max(1, participation.getPlannedSessions())), pace);
    }
}
