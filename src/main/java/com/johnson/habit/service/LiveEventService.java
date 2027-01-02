package com.johnson.habit.service;

import com.johnson.habit.dto.event.EventNewsDTO;
import com.johnson.habit.dto.event.LiveEventDTO;
import com.johnson.habit.dto.event.LiveEventDTO.Avatar;
import com.johnson.habit.dto.event.LiveEventDTO.Day;
import com.johnson.habit.dto.event.LiveEventDTO.DayState;
import com.johnson.habit.dto.event.LiveEventDTO.Item;
import com.johnson.habit.dto.event.LiveEventDTO.Offer;
import com.johnson.habit.dto.event.LiveEventDTO.Participation;
import com.johnson.habit.dto.event.LiveEventDTO.Progress;
import com.johnson.habit.dto.event.LiveEventDTO.Results;
import com.johnson.habit.dto.event.LiveEventDTO.Score;
import com.johnson.habit.dto.event.LiveEventDTO.Status;
import com.johnson.habit.dto.event.LiveEventDTO.Week;
import com.johnson.habit.dto.event.ParticipationRequest;
import com.johnson.habit.dto.habit.DayDTO.State;
import com.johnson.habit.dto.reward.AchievementDTO;
import com.johnson.habit.entity.EventHabit;
import com.johnson.habit.entity.EventParticipation;
import com.johnson.habit.entity.EventQuest;
import com.johnson.habit.entity.EventVisit;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.AvatarItem;
import com.johnson.habit.entity.enums.EventAchievement;
import com.johnson.habit.entity.enums.EventType;
import com.johnson.habit.entity.enums.Quest;
import com.johnson.habit.repository.EventParticipationRepository;
import com.johnson.habit.repository.EventVisitRepository;
import com.johnson.habit.repository.HabitRepository;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.email.EventJoined;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Taking part in an event. Everyone has the same days, and plays with one to three of their own habits. What was planned comes
 * from HabitCalendar like everything else, so rest days, breaks and moved sessions are never held against anyone.
 * A quest is saved when a check-in completes it, and only undoing that same day's check-in takes it back.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class LiveEventService {
    static final int MAX_HABITS = 3;
    private static final Set<String> ANSWERS = Set.of("YES", "A_BIT", "NO");
    /** In an avatar's choices: nothing in this slot, and back to what comes with the stage. */
    private static final String NOTHING = "NONE";
    private static final String BY_ITSELF = "AUTO";
    private static final Set<String> PAGES = Set.of("LANDING", "ENTRY");
    private static final Random RANDOM = new Random();

    private final LiveEvents events;
    private final EventParticipationRepository participations;
    private final HabitRepository habits;
    private final UserRepository users;
    private final EventVisitRepository visits;
    private final EventLog log;
    private final ApplicationEventPublisher publisher;

    /** For visitors: what is coming, on, or just over, without anything about anyone. */
    @Transactional(readOnly = true)
    public List<LiveEventDTO> open(LocalDate today) {
        return events.getList().entrySet().stream()
                .filter(event -> isShown(event.getValue(), today))
                .map(event -> describe(event.getKey(), event.getValue(), null, today)).toList();
    }

    /** The same, and whatever the user took part in, however long ago. */
    @Transactional(readOnly = true)
    public List<LiveEventDTO> mine(String username, LocalDate today) {
        Map<String, EventParticipation> joined = new HashMap<>();
        participations.findAllByUserUsername(username).stream().filter(p -> p.getLeftOn() == null)
                .forEach(p -> joined.put(p.getEventId(), p));
        return events.getList().entrySet().stream()
                .filter(event -> isShown(event.getValue(), today) || joined.containsKey(event.getKey()))
                .map(event -> {
                    EventParticipation participation = joined.get(event.getKey());
                    return describe(event.getKey(), event.getValue(), participation == null ? null
                            : describe(participation, event.getValue(), calendars(participation, today), today), today);
                }).toList();
    }

    public LiveEventDTO join(String username, String eventId, ParticipationRequest request, LocalDate today) {
        LiveEvents.Definition event = find(eventId);
        UserEntity user = lock(username);
        EventParticipation participation = participations.findByUserUsernameAndEventId(username, eventId).orElse(null);
        if (participation != null && participation.getLeftOn() == null) throw ApiException.conflict("You're already in");
        switch (event.status(today)) {
            case UPCOMING -> throw ApiException.conflict("People can't join this event yet");
            case ENDED, EXPIRED -> throw ApiException.conflict("This event is over");
            default -> { }
        }

        boolean isNew = participation == null;
        if (isNew) {
            if (today.isAfter(event.lastJoinDay())) throw ApiException.conflict("It's too late to join this one");
            participation = new EventParticipation();
            participation.setUser(user);
            participation.setEventId(eventId);
            participation.setJoinedOn(today);
            participation.setAvatar(starter());
        }
        participation.setLeftOn(null);
        // Someone who comes back carries on with what they had, misses included.
        if (isNew || canChoose(participation, event, today)) {
            if (request.habitIds() == null || request.lane() == null) throw ApiException.badRequest("Pick a habit and a lane");
            choose(participation, event, user, request, today);
        }
        if (isNew || request.showName() != null) participation.setShowName(Boolean.TRUE.equals(request.showName()));
        participations.save(participation);
        log.record(user.getId(), EventType.LIVE_EVENT_JOINED, participation.getId());
        publisher.publishEvent(new EventJoined(user.getId(), eventId, today));
        Map<UUID, HabitCalendar> calendars = calendars(participation, today);
        // What they already did today counts.
        if (event.status(today) == LiveEvents.Status.ACTIVE) complete(participation, event, user, calendars.values(), today);
        return describe(eventId, event, describe(participation, event, calendars, today), today);
    }

    /**
     * Habits and lane can be changed until the event has begun for someone. After that only a habit can be added, and
     * only when none of theirs is going any more: a ranking wouldn't mean much if people could move to an easier one.
     */
    public LiveEventDTO change(String username, String eventId, ParticipationRequest request, LocalDate today) {
        LiveEvents.Definition event = find(eventId);
        UserEntity user = lock(username);
        EventParticipation participation = in(username, eventId);
        if (request.habitIds() != null || request.lane() != null) {
            if (event.isOver(today)) throw ApiException.conflict("This event is over");
            boolean canChoose = canChoose(participation, event, today);
            if (request.lane() != null && request.lane() != participation.getLane() && !canChoose) {
                throw ApiException.conflict("Your lane is fixed until the event is over");
            }
            if (canChoose) {
                choose(participation, event, user, new ParticipationRequest(
                        request.habitIds() == null ? participation.getHabits().stream().map(EventHabit::getHabitId).toList() : request.habitIds(),
                        request.lane() == null ? participation.getLane() : request.lane(), null), today);
            } else if (request.habitIds() != null) {
                if (!needsHabit(participation)) throw ApiException.conflict("Your habits are fixed until the event is over");
                own(user, request.habitIds()).forEach(habit -> add(participation, habit, today));
            }
            participations.saveAndFlush(participation);
            if (event.status(today) == LiveEvents.Status.ACTIVE) {
                complete(participation, event, user, calendars(participation, today).values(), today);
            }
        }
        if (request.showName() != null) participation.setShowName(request.showName());
        return describe(eventId, event, describe(participation, event, calendars(participation, today), today), today);
    }

    /** What the avatar has on, slot by slot. Only what is unlocked. */
    public LiveEventDTO dress(String username, String eventId, Map<AvatarItem.Slot, String> choices, LocalDate today) {
        LiveEvents.Definition event = find(eventId);
        UserEntity user = lock(username);
        EventParticipation participation = in(username, eventId);
        if (event.isOver(today)) throw ApiException.conflict("This event is over, and your avatar stays as it was");
        Set<String> unlocked = new EventProgress(participation, event).unlocked().stream()
                .map(item -> item.slot() + "/" + item).collect(Collectors.toSet());
        choices.forEach((slot, item) -> {
            if (BY_ITSELF.equals(item) && !slot.isRequired()) participation.getAvatar().remove(slot.name());
            else if (NOTHING.equals(item) && !slot.isRequired() || unlocked.contains(slot + "/" + item)) {
                participation.getAvatar().put(slot.name(), item);
            } else throw ApiException.badRequest("That isn't yours to wear yet");
        });
        log.record(user.getId(), EventType.AVATAR_CUSTOMISED, participation.getId());
        return describe(eventId, event, describe(participation, event, calendars(participation, today), today), today);
    }

    /** One answer about whether it helped, once they are through. */
    public void feedback(String username, String eventId, String answer, LocalDate today) {
        LiveEvents.Definition event = find(eventId);
        lock(username);
        EventParticipation participation = in(username, eventId);
        if (!ANSWERS.contains(answer)) throw ApiException.badRequest("Unknown answer");
        if (!event.isOver(today)) throw ApiException.conflict("Tell us when it's over");
        participation.setFeedback(answer);
    }

    /** Opens of a public page, as a number per day. Each step stands alone, so two first visits at once both count. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void visited(String eventId, String page, LocalDate today) {
        if (!PAGES.contains(page) || !isShown(find(eventId), today)) throw ApiException.badRequest("Unknown page");
        LocalDate day = LocalDate.now(ZoneOffset.UTC);
        if (visits.add(eventId, page, day) > 0) return;
        EventVisit first = new EventVisit();
        first.setEventId(eventId);
        first.setPage(page);
        first.setVisitedOn(day);
        first.setVisits(1);
        try {
            visits.saveAndFlush(first);
        } catch (DataIntegrityViolationException someoneElseWasFirst) {
            visits.add(eventId, page, day);
        }
    }

    public void leave(String username, String eventId, LocalDate today) {
        UserEntity user = lock(username);
        EventParticipation participation = in(username, eventId);
        if (events.find(eventId).filter(event -> event.isOver(today)).isPresent()) throw ApiException.conflict("This event is over");
        if (participation.getCompletedOn() != null) throw ApiException.conflict("You already finished this one");
        participation.setLeftOn(today);
        log.record(user.getId(), EventType.LIVE_EVENT_LEFT, participation.getId());
    }

    /** After a check-in, with the user's row locked. Adds the XP of the quests it completed. Null without an event. */
    public EventNewsDTO checkedIn(UserEntity user, LocalDate today) {
        EventNewsDTO news = null;
        for (EventParticipation participation : running(user, today)) {
            LiveEvents.Definition event = find(participation.getEventId());
            EventProgress before = new EventProgress(participation, event);
            int stage = before.stage();
            Set<AvatarItem> had = before.unlocked();
            Set<EventAchievement> achieved = before.achievements().keySet();
            boolean wasCompleted = participation.getCompletedOn() != null;
            List<EventQuest> won = complete(participation, event, user, calendars(participation, today).values(), today);

            EventProgress now = new EventProgress(participation, event);
            boolean completed = !wasCompleted && participation.getCompletedOn() != null;
            List<AvatarItem> unlocked = now.unlocked().stream().filter(item -> !had.contains(item)).toList();
            List<AchievementDTO> achievements = now.achievements().entrySet().stream()
                    .filter(achievement -> !achieved.contains(achievement.getKey()))
                    .map(achievement -> describe(achievement.getKey(), achievement.getValue(), null)).toList();
            // With two events at once, the one with the bigger news is told.
            if (news == null || completed || news.quests().isEmpty()) {
                news = new EventNewsDTO(participation.getEventId(), event.getTheme(), event.getName(), now.days().size(),
                        participation.getTarget(), completed,
                        won.stream().map(quest -> new EventNewsDTO.Won(quest.getQuest(), quest.getXp())).toList(),
                        now.stage() > stage ? now.stage() : null, now.look(), unlocked, achievements);
            }
        }
        return news;
    }

    /** After an undo: takes back what today no longer shows, with its XP. Earlier days stay as they are. */
    public void undone(UserEntity user, LocalDate today) {
        for (EventParticipation participation : running(user, today)) {
            LiveEvents.Definition event = find(participation.getEventId());
            Collection<HabitCalendar> calendars = calendars(participation, today).values();
            takeBack(participation, user, today, true, daily(event, calendars, today));
            // The others count the days, so they come after today's own quests. A reflection stays a reflection.
            List<Progress> rest = new ArrayList<>(weekly(participation, event, calendars, today));
            rest.addAll(journey(participation, event));
            takeBack(participation, user, today, false, rest);
            if (today.equals(participation.getCompletedOn()) && new EventProgress(participation, event).days().size() < participation.getTarget()) {
                participation.setCompletedOn(null);
            }
        }
    }

    /** A weekly reflection was saved. With the user's row locked. */
    public void reflected(UserEntity user, LocalDate today) {
        for (EventParticipation participation : running(user, today)) {
            LiveEvents.Definition event = find(participation.getEventId());
            Integer xp = event.getQuests().get(Quest.REFLECT);
            if (xp == null || event.week(today) > event.wholeWeeks() || find(participation, event, Quest.REFLECT, today) != null) continue;
            win(participation, event, user, List.of(new Progress(Quest.REFLECT, 1, 1, xp, false)), today);
        }
    }

    /** Before a habit is deleted, records and all: what it did for a score stays, and today closes with it. */
    public void deleting(UserEntity user, Habit habit, LocalDate today) {
        for (EventParticipation participation : participations.findAllByUserUsername(user.getUsername())) {
            LiveEvents.Definition event = events.find(participation.getEventId()).orElse(null);
            if (event == null) continue;
            participation.getHabits().stream().filter(link -> link.getHabitId().equals(habit.getHabitId())).forEach(link -> {
                HabitCalendar.Tally tally = new EventProgress(participation, event)
                        .tally(link, new HabitCalendar(habit, today), today.plusDays(1));
                link.setKeptDone(tally.done());
                link.setKeptCounted(tally.counted());
            });
        }
    }

    /** A finished event is its own badge. It is only listed once it's there: nobody can earn a past event. */
    @Transactional(readOnly = true)
    public List<AchievementDTO> badges(String username) {
        return participations.findAllByUserUsername(username).stream()
                .filter(p -> p.getCompletedOn() != null)
                .sorted(Comparator.comparing(EventParticipation::getCompletedOn))
                .map(p -> {
                    // An event that was taken out of the settings keeps its badge under its id.
                    Optional<LiveEvents.Definition> event = events.find(p.getEventId());
                    return new AchievementDTO(p.getEventId(), event.map(LiveEvents.Definition::getName).orElse(p.getEventId()),
                            event.map(LiveEvents.Definition::getCondition).orElse("An event you finished."),
                            p.getCompletedOn(), null, null, event.map(LiveEvents.Definition::getTheme).orElse(null));
                }).toList();
    }

    /** About 80% of the days that are left, like the weekly challenge: 2 of 2, 2 of 3, 4 of 5, 5 of 7. */
    static int target(int possible) {
        return WeeklyChallenge.target(possible);
    }

    private void choose(EventParticipation participation, LiveEvents.Definition event, UserEntity user,
                        ParticipationRequest request, LocalDate today) {
        List<Habit> chosen = own(user, request.habitIds());
        LocalDate from = today.isBefore(event.getStartsOn()) ? event.getStartsOn() : today;
        List<HabitCalendar> calendars = chosen.stream().map(habit -> new HabitCalendar(habit, today)).toList();
        List<LocalDate> days = from.datesUntil(event.endsOn().plusDays(1)).toList();
        int possible = (int) days.stream().filter(date -> canShowUp(calendars, date, today)).count();
        if (possible < LiveEvents.MIN_DAYS) {
            throw ApiException.badRequest("You need a habit with at least " + LiveEvents.MIN_DAYS + " planned days before this ends");
        }
        participation.setLane(request.lane());
        participation.setTarget(target(possible));
        participation.setPlannedDays(days.size());
        participation.setPlannedSessions((int) calendars.stream().mapToLong(calendar -> days.stream().filter(calendar::isPlanned).count()).sum());
        Set<UUID> ids = new HashSet<>(request.habitIds());
        participation.getHabits().removeIf(link -> !ids.contains(link.getHabitId()));
        chosen.forEach(habit -> add(participation, habit, today));
    }

    private static void add(EventParticipation participation, Habit habit, LocalDate today) {
        if (participation.getHabits().stream().anyMatch(link -> link.getHabitId().equals(habit.getHabitId()))) return;
        EventHabit link = new EventHabit();
        link.setParticipation(participation);
        link.setHabitId(habit.getHabitId());
        link.setAddedOn(today);
        participation.getHabits().add(link);
    }

    /** Someone else's habit, or a stopped one, looks the same as one that doesn't exist. */
    private List<Habit> own(UserEntity user, List<UUID> ids) {
        Set<UUID> wanted = new LinkedHashSet<>(ids);
        if (wanted.isEmpty() || wanted.size() > MAX_HABITS) throw ApiException.badRequest("Pick one to " + MAX_HABITS + " habits");
        List<Habit> found = habits.findAllByUser(user).stream().filter(habit -> habit.isActive() && wanted.contains(habit.getHabitId())).toList();
        if (found.size() < wanted.size()) throw ApiException.notFound("Habit not found");
        return found;
    }

    /** Until the end of their first day, as long as nothing has been won. */
    private static boolean canChoose(EventParticipation participation, LiveEvents.Definition event, LocalDate today) {
        return participation.getQuests().isEmpty() && !today.isAfter(new EventProgress(participation, event).from());
    }

    private boolean needsHabit(EventParticipation participation) {
        return active(participation).isEmpty();
    }

    private List<Habit> active(EventParticipation participation) {
        return habitsOf(participation).stream().filter(Habit::isActive).toList();
    }

    /** A random look to begin with. Everything in it can be changed right away. */
    private static Map<String, String> starter() {
        Map<String, String> look = new HashMap<>();
        for (AvatarItem.Slot slot : AvatarItem.Slot.values()) {
            List<AvatarItem> free = Arrays.stream(AvatarItem.values()).filter(item -> item.slot() == slot && item.stage() == 1).toList();
            if (!free.isEmpty()) look.put(slot.name(), free.get(RANDOM.nextInt(free.size())).name());
        }
        return look;
    }

    /** Saves the quests that are met and weren't saved yet. */
    private List<EventQuest> complete(EventParticipation participation, LiveEvents.Definition event, UserEntity user,
                                      Collection<HabitCalendar> calendars, LocalDate today) {
        int stage = new EventProgress(participation, event).stage();
        List<EventQuest> won = new ArrayList<>(win(participation, event, user, daily(event, calendars, today), today));
        // These count the days, so today has to be among them first.
        List<Progress> rest = new ArrayList<>(weekly(participation, event, calendars, today));
        rest.addAll(journey(participation, event));
        won.addAll(win(participation, event, user, rest, today));

        EventProgress now = new EventProgress(participation, event);
        if (participation.getCompletedOn() == null && now.days().size() >= participation.getTarget()) {
            participation.setCompletedOn(today);
            log.record(user.getId(), EventType.LIVE_EVENT_COMPLETED, participation.getId());
        }
        if (now.stage() > stage) {
            // It puts on what the new stage brings, also where something else was chosen before.
            for (AvatarItem item : AvatarItem.values()) {
                if (item.stage() > stage && item.stage() <= now.stage()) participation.getAvatar().remove(item.slot().name());
            }
            log.record(user.getId(), EventType.AVATAR_EVOLVED, participation.getId());
        }
        return won;
    }

    private static List<EventQuest> win(EventParticipation participation, LiveEvents.Definition event, UserEntity user,
                                        List<Progress> quests, LocalDate today) {
        List<EventQuest> won = quests.stream()
                .filter(quest -> met(quest) && find(participation, event, quest.quest(), today) == null)
                .map(quest -> EventQuest.of(participation, quest.quest(), EventQuest.slot(quest.quest(), today, event.week(today)), today, quest.xp()))
                .toList();
        participation.getQuests().addAll(won);
        user.setXp(user.getXp() + won.stream().mapToInt(EventQuest::getXp).sum());
        return won;
    }

    /** Takes back what was won today and isn't met any more, either the daily quests or all the others. */
    private static void takeBack(EventParticipation participation, UserEntity user, LocalDate today, boolean daily, List<Progress> now) {
        Set<Quest> met = now.stream().filter(LiveEventService::met).map(Progress::quest).collect(Collectors.toSet());
        List<EventQuest> gone = participation.getQuests().stream()
                .filter(quest -> quest.getEarnedOn().equals(today) && quest.getQuest() != Quest.REFLECT
                        && quest.getQuest().isDaily() == daily && !met.contains(quest.getQuest())).toList();
        participation.getQuests().removeAll(gone);
        user.setXp(Math.max(0, user.getXp() - gone.stream().mapToInt(EventQuest::getXp).sum()));
    }

    /** Today's quests, straight from the habits. Only what is possible today is listed, so a rest day has none. */
    private static List<Progress> daily(LiveEvents.Definition event, Collection<HabitCalendar> calendars, LocalDate today) {
        int planned = 0;
        int done = 0;
        int full = 0;
        boolean comeback = false;
        boolean cameBack = false;
        for (HabitCalendar calendar : calendars) {
            if (!calendar.isPlanned(today)) continue;
            planned++;
            State state = calendar.state(today);
            boolean showedUp = showedUp(state);
            if (showedUp) done++;
            if (state == State.COMPLETED) full++;
            if (calendar.missedBefore() != null && (showedUp || calendar.isOpen(today))) {
                comeback = true;
                if (showedUp) cameBack = true;
            }
        }
        List<Progress> quests = new ArrayList<>();
        if (planned == 0) return quests;
        add(quests, event, Quest.SHOW_UP, Math.min(done, 1), 1);
        if (planned == 1) add(quests, event, Quest.ALL_IN, full, 1);
        else add(quests, event, Quest.ALL_IN, done, planned);
        if (comeback) add(quests, event, Quest.COMEBACK, cameBack ? 1 : 0, 1);
        return quests;
    }

    private static void add(List<Progress> quests, LiveEvents.Definition event, Quest quest, int done, int goal) {
        Integer xp = event.getQuests().get(quest);
        if (xp != null) quests.add(new Progress(quest, done, goal, xp, false));
    }

    private static boolean met(Progress quest) {
        return quest.done() >= quest.goal();
    }

    /** This week's. The plan decides how much a good week takes, so a week with one planned day doesn't have that quest. */
    private static List<Progress> weekly(EventParticipation participation, LiveEvents.Definition event,
                                         Collection<HabitCalendar> calendars, LocalDate today) {
        List<Progress> quests = new ArrayList<>();
        int week = event.week(today);
        if (today.isBefore(event.getStartsOn()) || week > event.wholeWeeks()) return quests;
        EventProgress progress = new EventProgress(participation, event);
        LocalDate first = event.getStartsOn().plusDays((week - 1) * 7L);
        int done = (int) progress.days().stream().filter(day -> event.week(day) == week).count();
        int planned = (int) first.datesUntil(first.plusDays(7)).filter(date -> !date.isBefore(progress.from()))
                .filter(date -> progress.days().contains(date) || calendars.stream().anyMatch(calendar -> calendar.isPlanned(date))).count();
        EventQuest saved = find(participation, event, Quest.GOOD_WEEK, today);
        int goal = WeeklyChallenge.target(planned);
        if (saved != null) quests.add(new Progress(Quest.GOOD_WEEK, done, goal, saved.getXp(), true));
        else if (planned >= WeeklyChallenge.MIN_PLANNED) add(quests, event, Quest.GOOD_WEEK, done, goal);
        saved = find(participation, event, Quest.REFLECT, today);
        if (saved != null) quests.add(new Progress(Quest.REFLECT, 1, 1, saved.getXp(), true));
        else add(quests, event, Quest.REFLECT, 0, 1);
        return quests;
    }

    private static List<Progress> journey(EventParticipation participation, LiveEvents.Definition event) {
        int done = new EventProgress(participation, event).days().size();
        return event.getQuests().keySet().stream().filter(quest -> quest.every() == Quest.Every.EVENT).sorted().map(quest -> {
            EventQuest saved = find(participation, event, quest, event.getStartsOn());
            int goal = goal(quest, participation);
            return new Progress(quest, Math.min(done, goal), goal, saved == null ? event.getQuests().get(quest) : saved.getXp(), saved != null);
        }).toList();
    }

    private static int goal(Quest quest, EventParticipation participation) {
        int target = participation.getTarget();
        return switch (quest) {
            case FIRST_FIVE -> Math.min(5, target);
            case HALFWAY -> (target + 1) / 2;
            default -> target;
        };
    }

    private static EventQuest find(EventParticipation participation, LiveEvents.Definition event, Quest quest, LocalDate day) {
        String slot = EventQuest.slot(quest, day, event.week(day));
        return participation.getQuests().stream()
                .filter(done -> done.getQuest() == quest && done.getSlot().equals(slot)).findFirst().orElse(null);
    }

    private static boolean showedUp(State state) {
        return state == State.COMPLETED || state == State.MINIMUM;
    }

    /** Something is still open that day, or today is already done. */
    private static boolean canShowUp(Collection<HabitCalendar> calendars, LocalDate date, LocalDate today) {
        return calendars.stream().anyMatch(calendar -> calendar.isOpen(date) || date.equals(today) && showedUp(calendar.state(date)));
    }

    private List<EventParticipation> running(UserEntity user, LocalDate today) {
        return participations.findAllByUserUsername(user.getUsername()).stream()
                .filter(p -> p.getLeftOn() == null && !today.isBefore(p.getJoinedOn()))
                .filter(p -> events.find(p.getEventId()).filter(event -> event.status(today) == LiveEvents.Status.ACTIVE).isPresent())
                .toList();
    }

    private EventParticipation in(String username, String eventId) {
        return participations.findByUserUsernameAndEventId(username, eventId).filter(p -> p.getLeftOn() == null)
                .orElseThrow(() -> ApiException.notFound("You're not in this event"));
    }

    private List<Habit> habitsOf(EventParticipation participation) {
        return habits.findAllById(participation.getHabits().stream().map(EventHabit::getHabitId).toList());
    }

    /** Of the habits they play with, by id. */
    private Map<UUID, HabitCalendar> calendars(EventParticipation participation, LocalDate today) {
        return habitsOf(participation).stream().collect(Collectors.toMap(Habit::getHabitId, habit -> new HabitCalendar(habit, today)));
    }

    private static boolean isShown(LiveEvents.Definition event, LocalDate today) {
        return event.status(today) != LiveEvents.Status.EXPIRED;
    }

    private LiveEventDTO describe(String id, LiveEvents.Definition event, Participation participation, LocalDate today) {
        List<Offer> offers = event.getQuests().entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(quest -> new Offer(quest.getKey(), quest.getValue())).toList();
        Results results = !event.isOver(today) ? null : new Results(participations.countByEventIdAndLeftOnIsNull(id),
                participations.countDaysShownUp(id), participations.countByEventIdAndCompletedOnIsNotNull(id));
        return new LiveEventDTO(id, event.getTheme(), event.getName(), event.getDescription(), event.getDays(), event.getStartsOn(),
                event.endsOn(), event.getStartsOn().minusDays(event.getRegistrationDays()), event.lastJoinDay(), event.status(today),
                offers, results, participation);
    }

    private Participation describe(EventParticipation participation, LiveEvents.Definition event,
                                   Map<UUID, HabitCalendar> byId, LocalDate today) {
        boolean active = event.status(today) == LiveEvents.Status.ACTIVE;
        Collection<HabitCalendar> calendars = byId.values();
        EventProgress progress = new EventProgress(participation, event);
        Set<LocalDate> showedUp = progress.days();
        List<Day> days = event.getStartsOn().datesUntil(event.endsOn().plusDays(1))
                .map(date -> new Day(date, state(date, participation, showedUp, calendars, today))).toList();
        int remaining = (int) days.stream().filter(day -> !day.date().isBefore(today) && !showedUp.contains(day.date()))
                .filter(day -> canShowUp(calendars, day.date(), today)).count();

        List<Progress> daily = new ArrayList<>();
        if (active) {
            Map<Quest, Progress> now = new EnumMap<>(Quest.class);
            daily(event, calendars, today).forEach(quest -> now.put(quest.quest(), quest));
            // One that was completed stays, even if the habit behind it is gone by now.
            for (Quest quest : event.getQuests().keySet().stream().filter(Quest::isDaily).sorted().toList()) {
                EventQuest saved = find(participation, event, quest, today);
                Progress open = now.get(quest);
                if (saved != null) {
                    int goal = open == null ? 1 : open.goal();
                    daily.add(new Progress(quest, goal, goal, saved.getXp(), true));
                } else if (open != null) {
                    daily.add(open);
                }
            }
        }
        List<Progress> weekly = active ? weekly(participation, event, calendars, today) : List.of();
        int number = event.week(today);
        Week week = weekly.isEmpty() ? null : new Week(number, event.getStartsOn().plusDays(number * 7L - 1), weekly);

        LocalDate settled = EventProgress.settled(today);
        HabitCalendar.Tally tally = progress.tally(byId, settled);
        Map<EventAchievement, LocalDate> achieved = progress.achievements();
        Set<AvatarItem> unlocked = progress.unlocked();
        List<EventAchievement> possible = progress.possible();
        Avatar avatar = new Avatar(progress.stage(), progress.stageGoals(), progress.look(), Arrays.stream(AvatarItem.values())
                .filter(item -> item.achievement() == null || possible.contains(item.achievement()))
                .map(item -> new Item(item, item.slot(), unlocked.contains(item), item.stage(), item.achievement())).toList());

        Status status = participation.getCompletedOn() != null ? Status.COMPLETED : event.isOver(today) ? Status.ENDED : Status.UNDER_WAY;
        List<UUID> going = active(participation).stream().map(Habit::getHabitId).toList();
        return new Participation(status, participation.getJoinedOn(), participation.getCompletedOn(), participation.getLane(),
                going, displayName(participation, false), participation.isShowName(), !event.isOver(today) && canChoose(participation, event, today),
                !event.isOver(today) && going.isEmpty(), participation.getTarget(), showedUp.size(), remaining,
                new Score(tally.done(), tally.counted(), percent(tally), Math.max(0, progress.neededToRank(settled) - tally.counted())),
                days, daily, week, journey(participation, event),
                possible.stream().map(achievement -> describe(achievement, achieved.get(achievement), progress.progress(achievement))).toList(),
                avatar, participation.getQuests().size(), progress.xp(), participation.getFeedback());
    }

    private static AchievementDTO describe(EventAchievement achievement, LocalDate on, int[] progress) {
        return new AchievementDTO(achievement.name(), achievement.getTitle(), achievement.getCondition(), on,
                progress == null ? null : progress[0], progress == null ? null : progress[1], null);
    }

    /** To one decimal. Ranking uses the exact numbers. */
    static Double percent(HabitCalendar.Tally tally) {
        return tally.counted() == 0 ? null : Math.round(1000.0 * tally.done() / tally.counted()) / 10.0;
    }

    /** Their first name if they want that, and otherwise a number that stays the same throughout the event. */
    static String displayName(EventParticipation participation, boolean hidden) {
        String name = participation.getUser().getName();
        if (participation.isShowName() && !hidden && name != null && !name.isBlank()) return name.trim().split("\\s+")[0];
        return "Player " + (1000 + Math.floorMod(participation.getId().hashCode(), 9000));
    }

    private static DayState state(LocalDate date, EventParticipation participation, Set<LocalDate> showedUp,
                                  Collection<HabitCalendar> calendars, LocalDate today) {
        if (showedUp.contains(date)) return DayState.SHOWED_UP;
        if (date.isBefore(participation.getJoinedOn())) return DayState.BEFORE;
        if (calendars.stream().noneMatch(calendar -> calendar.isPlanned(date))) return DayState.REST;
        if (date.equals(today)) return DayState.TODAY;
        return date.isBefore(today) ? DayState.MISSED : DayState.AHEAD;
    }

    private LiveEvents.Definition find(String id) {
        return events.find(id).orElseThrow(() -> ApiException.notFound("Event not found"));
    }

    private UserEntity lock(String username) {
        return Optional.ofNullable(users.findByUsernameForUpdate(username))
                .orElseThrow(() -> ApiException.notFound("User not found"));
    }
}
