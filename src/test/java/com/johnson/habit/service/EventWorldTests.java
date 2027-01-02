package com.johnson.habit.service;

import com.johnson.habit.dto.event.EventNewsDTO;
import com.johnson.habit.dto.event.LeaderboardDTO;
import com.johnson.habit.dto.event.LiveEventDTO;
import com.johnson.habit.dto.event.LiveEventDTO.Participation;
import com.johnson.habit.dto.event.LiveEventDTO.Progress;
import com.johnson.habit.dto.event.LiveEventDTO.Score;
import com.johnson.habit.dto.event.ParticipationRequest;
import com.johnson.habit.dto.habit.CheckInRequest;
import com.johnson.habit.dto.habit.HabitPlanRequest;
import com.johnson.habit.dto.habit.RescheduleRequest;
import com.johnson.habit.dto.habit.SkipRequest;
import com.johnson.habit.dto.habit.WeeklyReflectionRequest;
import com.johnson.habit.entity.UserBlock;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.AvatarItem;
import com.johnson.habit.entity.enums.AvatarItem.Slot;
import com.johnson.habit.entity.enums.EventAchievement;
import com.johnson.habit.entity.enums.HabitCategory;
import com.johnson.habit.entity.enums.Lane;
import com.johnson.habit.repository.EventParticipationRepository;
import com.johnson.habit.repository.EventVisitRepository;
import com.johnson.habit.repository.UserBlockRepository;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.exception.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static com.johnson.habit.entity.enums.Quest.*;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Thirty days from Monday 1 June 2026, with everything in application.properties: avatars, lanes, scores and weeks. */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:world;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "live-events.list.huss-mode.name=HUSS MODE", "live-events.list.huss-mode.description=Show up.", "live-events.list.huss-mode.theme=huss",
        "live-events.list.huss-mode.condition=Showed up.", "live-events.list.huss-mode.starts-on=2026-06-01", "live-events.list.huss-mode.days=30",
        "live-events.list.huss-mode.registration-days=7", "live-events.list.huss-mode.join-days-left=7",
        "live-events.list.huss-mode.quests.show-up=5", "live-events.list.huss-mode.quests.all-in=5", "live-events.list.huss-mode.quests.comeback=10",
        "live-events.list.huss-mode.quests.good-week=25", "live-events.list.huss-mode.quests.reflect=10",
        "live-events.list.huss-mode.quests.first-five=20", "live-events.list.huss-mode.quests.halfway=40", "live-events.list.huss-mode.quests.finish=100"})
@AutoConfigureMockMvc
class EventWorldTests {
    private static final String HUSS = "huss-mode";
    private static final LocalDate START = LocalDate.of(2026, 6, 1);
    private static final LocalDate END = START.plusDays(29);
    private static final DayOfWeek[] DAILY = DayOfWeek.values();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired HabitService habits;
    @Autowired LiveEventService events;
    @Autowired EventLeaderboardService leaderboard;
    @Autowired WeeklyReviewService reviews;
    @Autowired LiveEvents definitions;
    @Autowired UserRepository users;
    @Autowired UserBlockRepository blocks;
    @Autowired EventVisitRepository visits;
    @Autowired EventParticipationRepository participations;

    private String ada;
    private String ben;

    @BeforeEach
    void people() {
        ada = person("Ada Lovelace");
        ben = person("Ben Stone");
    }

    @AfterEach
    void everyoneGoesHome() {
        definitions.find(HUSS).orElseThrow().setDays(30);
        participations.deleteAll();
    }

    /* ---------- Coming in ---------- */

    @Test
    void peopleCanJoinAWeekAheadAndNothingCountsBeforeItStarts() {
        UUID read = habit(ada, "Read", START.minusDays(20), DAILY);
        assertEquals(LiveEvents.Status.UPCOMING, event(ada, START.minusDays(8)).getStatus());
        assertEquals(HttpStatus.CONFLICT, refused(() -> join(ada, Lane.LEARNING, START.minusDays(8), read)));
        LocalDate early = START.minusDays(3);
        assertEquals(LiveEvents.Status.REGISTRATION, event(ada, early).getStatus());
        Participation joined = join(ada, Lane.LEARNING, early, read);
        assertEquals(24, joined.getTarget());
        assertEquals(30, joined.getRemaining());
        assertEquals(List.of(), joined.getToday());
        assertNull(joined.getWeek());
        assertNull(checkIn(ada, read, early));
        assertEquals(new Score(0, 0, null, 4), mine(ada, START).getScore());
        assertEquals(1, checkIn(ada, read, START).done());
    }

    @Test
    void joiningClosesAWeekBeforeTheEnd() {
        UUID read = habit(ada, "Read", START, DAILY);
        assertEquals(HttpStatus.CONFLICT, refused(() -> join(ada, Lane.LEARNING, END.minusDays(5), read)));
        Participation late = join(ada, Lane.LEARNING, END.minusDays(6), read);
        assertEquals(5, late.getTarget()); // of 7
        assertEquals(0, late.getScore().counted()); // the three weeks before aren't held against anyone
    }

    @Test
    void itTakesOneToThreeHabitsOfOnesOwnAndALane() {
        UUID bens = habit(ben, "Secret", START, DAILY);
        UUID read = habit(ada, "Read", START, DAILY);
        UUID[] many = {read, habit(ada, "A", START, DAILY), habit(ada, "B", START, DAILY), habit(ada, "C", START, DAILY)};
        assertEquals(HttpStatus.NOT_FOUND, refused(() -> join(ada, Lane.FITNESS, START, bens)));
        assertEquals(HttpStatus.BAD_REQUEST, refused(() -> join(ada, Lane.FITNESS, START, many)));
        assertEquals(HttpStatus.BAD_REQUEST, refused(() -> join(ada, Lane.FITNESS, START)));
        assertEquals(HttpStatus.BAD_REQUEST, refused(() -> join(ada, null, START, read)));
        habits.archiveHabit(ada, many[1], START);
        assertEquals(HttpStatus.NOT_FOUND, refused(() -> join(ada, Lane.FITNESS, START, many[1])));
        assertNull(event(ada, START).getParticipation());
        assertEquals(Lane.FITNESS, join(ada, Lane.FITNESS, START, read, many[2]).getLane());
    }

    @Test
    void laneAndHabitsAreFixedOnceItHasBegun() {
        UUID read = habit(ada, "Read", START, DAILY);
        UUID walk = habit(ada, "Walk", START, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);
        assertTrue(join(ada, Lane.LEARNING, START, read).isCanChoose());
        Participation changed = change(ada, START, Lane.FITNESS, walk);
        assertEquals(Lane.FITNESS, changed.getLane());
        assertEquals(List.of(walk), changed.getHabitIds());
        assertEquals(10, changed.getTarget()); // of 13
        checkIn(ada, walk, START);
        assertFalse(mine(ada, START).isCanChoose());
        assertEquals(HttpStatus.CONFLICT, refused(() -> change(ada, START, Lane.GROWTH)));
        assertEquals(HttpStatus.CONFLICT, refused(() -> change(ada, START, null, read)));

        UUID bens = habit(ben, "Run", START, DAILY);
        join(ben, Lane.FITNESS, START, bens);
        assertEquals(HttpStatus.CONFLICT, refused(() -> change(ben, START.plusDays(1), Lane.GROWTH))); // no new start after a missed day
        events.leave(ben, HUSS, START.plusDays(2));
        UUID other = habit(ben, "Nap", START, DAILY);
        Participation back = join(ben, Lane.GROWTH, START.plusDays(2), other);
        assertEquals(Lane.FITNESS, back.getLane());
        assertEquals(List.of(bens), back.getHabitIds());
        assertEquals(2, back.getScore().counted());
    }

    @Test
    void someoneWhoseHabitIsGoneCanBringAnother() {
        UUID read = habit(ada, "Read", START, DAILY);
        join(ada, Lane.LEARNING, START, read);
        for (int day = 0; day < 4; day++) checkIn(ada, read, START.plusDays(day));
        LocalDate friday = START.plusDays(4);
        habits.archiveHabit(ada, read, friday);
        assertTrue(mine(ada, friday).isNeedsHabit());
        UUID study = habit(ada, "Study", friday, DAILY);
        assertFalse(change(ada, friday, null, study).isNeedsHabit());
        assertEquals(5, checkIn(ada, study, friday).done());
        assertEquals(new Score(5, 6, 83.3, 0), mine(ada, friday.plusDays(1)).getScore()); // the day it was stopped was still planned
    }

    /* ---------- The avatar ---------- */

    @Test
    void everyoneStartsWithAFullAvatarThatGrowsWithTheDaysTheyShowUp() {
        UUID read = habit(ada, "Read", START, DAILY);
        LiveEventDTO.Avatar avatar = join(ada, Lane.LEARNING, START, read).getAvatar();
        assertEquals(1, avatar.stage());
        assertEquals(List.of(0, 3, 9, 16, 24), avatar.stageGoals());
        assertEquals(Set.of(Slot.BODY, Slot.SKIN, Slot.HAIR, Slot.HAIR_COLOR, Slot.OUTFIT), avatar.look().keySet());

        assertNull(checkIn(ada, read, START).newStage());
        checkIn(ada, read, START.plusDays(1));
        EventNewsDTO third = checkIn(ada, read, START.plusDays(2));
        assertEquals(2, third.newStage());
        assertEquals(AvatarItem.HOODIE, third.look().get(Slot.OUTFIT));
        assertEquals(List.of(AvatarItem.HOODIE, AvatarItem.SNEAKERS, AvatarItem.ROUND_GLASSES, AvatarItem.PARK), third.unlocked());

        // A long time without a single check-in takes nothing away.
        assertEquals(third.look(), mine(ada, END).getAvatar().look());
        assertEquals(2, mine(ada, END).getAvatar().stage());
    }

    @Test
    void aWholeMonthLeadsToALegend() {
        UUID read = habit(ada, "Read", START, DAILY);
        join(ada, Lane.LEARNING, START, read);
        Map<Integer, Integer> evolved = new TreeMap<>();
        for (int day = 0; day < 30; day++) {
            if (day % 7 == 6) continue; // Sundays off, and that's enough
            EventNewsDTO news = checkIn(ada, read, START.plusDays(day));
            if (news.newStage() != null) evolved.put(news.newStage(), news.done());
            assertEquals(news.done() == 24, news.completed());
        }
        assertEquals(Map.of(2, 3, 3, 9, 4, 16, 5, 24), evolved);
        LocalDate after = END.plusDays(1);
        Participation end = mine(ada, after);
        assertEquals(LiveEventDTO.Status.COMPLETED, end.getStatus());
        assertEquals(AvatarItem.LEGEND_ARMOUR, end.getAvatar().look().get(Slot.OUTFIT));
        assertTrue(end.getAvatar().items().stream().allMatch(LiveEventDTO.Item::unlocked));
        assertTrue(end.getAchievements().stream().allMatch(achievement -> achievement.getEarnedOn() != null));
        assertEquals(7, end.getAchievements().size());
        assertEquals(new Score(26, 30, 86.7, 0), end.getScore());
        assertEquals(26, end.getDone());
        // Years later it is all still there.
        assertEquals(end.getAvatar(), mine(ada, END.plusYears(2)).getAvatar());
        assertEquals(LiveEvents.Status.EXPIRED, event(ada, END.plusDays(8)).getStatus());
    }

    @Test
    void onlyWhatIsUnlockedCanBeWorn() {
        UUID read = habit(ada, "Read", START, DAILY);
        join(ada, Lane.LEARNING, START, read);
        assertEquals(AvatarItem.SKIN_5, dress(ada, START, Map.of(Slot.SKIN, "SKIN_5")).get(Slot.SKIN));
        Map<Slot, AvatarItem> her = dress(ada, START, Map.of(Slot.BODY, "BODY_FEMALE", Slot.HAIR, "HAIR_BRAIDS"));
        assertEquals(AvatarItem.BODY_FEMALE, her.get(Slot.BODY));
        assertEquals(AvatarItem.HAIR_BRAIDS, her.get(Slot.HAIR));
        for (Map<Slot, String> no : List.of(Map.of(Slot.HAT, "FLAME_CROWN"), Map.of(Slot.HAT, "SKIN_1"), Map.of(Slot.SKIN, "NONE"),
                Map.of(Slot.OUTFIT, "HOODIE"), Map.of(Slot.HAT, "nonsense"))) {
            assertEquals(HttpStatus.BAD_REQUEST, refused(() -> dress(ada, START, no)));
        }
        for (int day = 0; day < 3; day++) checkIn(ada, read, START.plusDays(day));
        LocalDate wed = START.plusDays(2);
        assertFalse(dress(ada, wed, Map.of(Slot.GLASSES, "NONE")).containsKey(Slot.GLASSES));
        assertEquals(AvatarItem.ROUND_GLASSES, dress(ada, wed, Map.of(Slot.GLASSES, "AUTO")).get(Slot.GLASSES));
        assertEquals(AvatarItem.TEE_SKY, dress(ada, wed, Map.of(Slot.OUTFIT, "TEE_SKY")).get(Slot.OUTFIT));
        habits.undoCheckIn(ada, read, wed);
        assertEquals(1, mine(ada, wed).getAvatar().stage());
        assertEquals(HttpStatus.CONFLICT, refused(() -> dress(ada, END.plusDays(1), Map.of(Slot.SKIN, "SKIN_1"))));
        assertEquals(HttpStatus.NOT_FOUND, refused(() -> dress(ben, START, Map.of(Slot.SKIN, "SKIN_1"))));
    }

    @Test
    void undoingTheCheckInThatEvolvedItGoesBackAndDoesNotPayTwice() {
        UUID read = habit(ada, "Read", START, DAILY);
        join(ada, Lane.LEARNING, START, read);
        for (int day = 0; day < 4; day++) checkIn(ada, read, START.plusDays(day));
        LocalDate fri = START.plusDays(4);
        int before = xp(ada);
        for (int again = 0; again < 3; again++) {
            EventNewsDTO news = checkIn(ada, read, fri);
            assertEquals(List.of(AvatarItem.RUNNERS), news.unlocked());
            assertEquals(List.of("FIRST_FIVE"), news.achievements().stream().map(a -> a.getId()).toList());
            assertEquals(Set.of(SHOW_UP, ALL_IN, GOOD_WEEK, FIRST_FIVE), questsOf(news));
            assertEquals(before + 10 + 5 + 5 + 25 + 20, xp(ada));
            habits.undoCheckIn(ada, read, fri);
            assertEquals(before, xp(ada));
            assertFalse(mine(ada, fri).getWeek().quests().getFirst().completed());
        }
    }

    /* ---------- Weeks ---------- */

    @Test
    void aGoodWeekFollowsThePlanAndPaysOncePerWeek() {
        UUID walk = habit(ada, "Walk", START, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);
        join(ada, Lane.FITNESS, START, walk);
        LiveEventDTO.Week first = mine(ada, START).getWeek();
        assertEquals(1, first.number());
        assertEquals(START.plusDays(6), first.endsOn());
        assertEquals(new Progress(GOOD_WEEK, 0, 2, 25, false), first.quests().getFirst());
        assertEquals(Set.of(SHOW_UP, ALL_IN), questsOf(checkIn(ada, walk, START)));
        assertEquals(List.of(), mine(ada, START.plusDays(1)).getToday()); // Tuesday asks for nothing
        assertEquals(Set.of(SHOW_UP, ALL_IN, GOOD_WEEK), questsOf(checkIn(ada, walk, START.plusDays(2))));
        assertEquals(Set.of(SHOW_UP, ALL_IN), questsOf(checkIn(ada, walk, START.plusDays(4)))); // the week is already good
        checkIn(ada, walk, START.plusDays(7));
        assertTrue(questsOf(checkIn(ada, walk, START.plusDays(9))).contains(GOOD_WEEK));
        assertEquals(2, mine(ada, START.plusDays(7)).getWeek().number());
        assertNull(mine(ada, END).getWeek()); // two days are no week
    }

    @Test
    void lookingBackIsAQuestOnceAWeekAndNeedsSomethingToLookBackOn() {
        reflect(ben, START);
        UUID read = habit(ada, "Read", START, DAILY);
        join(ada, Lane.LEARNING, START, read);
        reflect(ada, START); // about the week before, when nothing was planned
        assertEquals(0, xp(ada));
        checkIn(ada, read, START);
        int before = xp(ada);
        LocalDate sunday = START.plusDays(6);
        reflect(ada, sunday);
        reflect(ada, sunday);
        assertEquals(before + 10, xp(ada));
        assertTrue(mine(ada, sunday).getWeek().quests().getLast().completed());
        reflect(ada, START.plusDays(7)); // the same week again, but a new week of the event
        assertEquals(before + 20, xp(ada));
        assertEquals(1, mine(ada, sunday).getAvatar().stage());
    }

    /* ---------- The score ---------- */

    @Test
    void theScoreIsWhatWasDoneOfWhatWasPlannedSoFar() {
        UUID read = habit(ada, "Read", START, DAILY);
        join(ada, Lane.LEARNING, START, read);
        assertEquals(new Score(0, 0, null, 4), mine(ada, START).getScore()); // today is still open, and so is the rest
        checkIn(ada, read, START);
        assertEquals(new Score(1, 1, 100.0, 3), mine(ada, START).getScore());
        assertEquals(new Score(1, 2, 50.0, 2), mine(ada, START.plusDays(2)).getScore());
        CheckInRequest small = new CheckInRequest();
        small.setHabitId(read);
        small.setMinimum(true);
        habits.checkInToHabit(ada, small, START.plusDays(2));
        assertEquals(new Score(2, 3, 66.7, 1), mine(ada, START.plusDays(2)).getScore());
        SkipRequest skip = new SkipRequest();
        skip.setDate(START.plusDays(3));
        habits.skip(ada, read, skip, START.plusDays(3));
        assertEquals(new Score(2, 4, 50.0, 0), mine(ada, START.plusDays(3)).getScore());
        assertEquals(HttpStatus.CONFLICT, refused(() -> checkIn(ada, read, START))); // no second time
        assertEquals(new Score(2, 30, 6.7, 0), mine(ada, END.plusDays(40)).getScore()); // nothing after the end
    }

    @Test
    void restDaysAndDaysBeforeJoiningDoNotCount() {
        UUID walk = habit(ada, "Walk", START.minusDays(10), DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);
        join(ada, Lane.FITNESS, START.plusDays(2), walk);
        assertEquals(new Score(0, 2, 0.0, 2), mine(ada, START.plusDays(7)).getScore()); // Wednesday and Friday
    }

    @Test
    void changingThePlanDoesNotUndoAMiss() {
        UUID read = habit(ada, "Read", START, DAILY);
        join(ada, Lane.LEARNING, START, read);
        LocalDate tue = START.plusDays(1);
        habits.updateHabit(ada, read, plan("Read", DayOfWeek.MONDAY), tue); // late on a day that was planned
        assertEquals(new Score(0, 2, 0.0, 2), mine(ada, START.plusDays(5)).getScore()); // Monday and Tuesday, and no more after
        // A day that wasn't planned when it began adds nothing to the score. The avatar still gets it.
        habits.updateHabit(ada, read, plan("Read", DayOfWeek.MONDAY, DayOfWeek.THURSDAY), START.plusDays(3));
        checkIn(ada, read, START.plusDays(3));
        assertEquals(new Score(0, 2, 0.0, 2), mine(ada, START.plusDays(5)).getScore());
        assertEquals(1, mine(ada, START.plusDays(5)).getDone());
    }

    @Test
    void pausingCountsFromTheNextDayAndCannotBeUsedToPickTheGoodDays() {
        UUID read = habit(ada, "Read", START, DAILY);
        join(ada, Lane.LEARNING, START, read);
        checkIn(ada, read, START);
        habits.pause(ada, read, START.plusDays(1));
        assertEquals(new Score(1, 2, 50.0, 2), mine(ada, START.plusDays(5)).getScore()); // a break costs nothing more
        habits.resume(ada, read, START.plusDays(5));
        checkIn(ada, read, START.plusDays(5));
        habits.pause(ada, read, START.plusDays(6));
        assertEquals(new Score(1, 3, 33.3, 1), mine(ada, START.plusDays(8)).getScore());
    }

    @Test
    void deletingAHabitKeepsItsMissesAndItsSessions() {
        UUID read = habit(ada, "Read", START, DAILY);
        UUID walk = habit(ada, "Walk", START, DAILY);
        join(ada, Lane.LEARNING, START, read, walk);
        checkIn(ada, read, START);
        LocalDate wed = START.plusDays(2);
        assertEquals(new Score(1, 4, 25.0, 0), mine(ada, wed).getScore());
        habits.deleteHabit(ada, walk, wed);
        assertEquals(new Score(1, 5, 20.0, 0), mine(ada, wed).getScore());
        habits.deleteHabit(ada, read, wed);
        assertEquals(new Score(1, 6, 16.7, 0), mine(ada, wed.plusDays(1)).getScore());
        assertEquals(1, mine(ada, END).getDone());
        assertTrue(mine(ada, wed).isNeedsHabit());
    }

    @Test
    void aMovedSessionCountsOnceOnItsNewDay() {
        UUID walk = habit(ada, "Walk", START, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);
        join(ada, Lane.FITNESS, START, walk);
        LocalDate tue = START.plusDays(1);
        move(walk, START, START.plusDays(3), tue);
        assertEquals(0, mine(ada, tue).getScore().counted()); // open again
        habits.skip(ada, walk, skipOn(START.plusDays(2)), START.plusDays(2));
        checkIn(ada, walk, START.plusDays(3));
        assertEquals(new Score(1, 2, 50.0, 2), mine(ada, START.plusDays(3)).getScore());
        // Moved again and again it's still one, and past the end it's a miss.
        move(walk, START.plusDays(4), START.plusDays(5), START.plusDays(4));
        assertEquals(new Score(1, 3, 33.3, 1), mine(ada, START.plusDays(6)).getScore());
        LocalDate last = START.plusDays(28); // Monday, the event ends on Tuesday
        int before = mine(ada, last).getScore().counted();
        move(walk, last, last.plusDays(3), last);
        assertEquals(before + 1, mine(ada, last).getScore().counted());
    }

    /* ---------- Lanes ---------- */

    @Test
    void theShareCountsAndNotTheNumberOfSessions() {
        UUID walk = habit(ada, "Walk", START, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);
        join(ada, Lane.FITNESS, START, walk);
        UUID[] bens = {habit(ben, "A", START, DAILY), habit(ben, "B", START, DAILY), habit(ben, "C", START, DAILY)};
        join(ben, Lane.FITNESS, START, bens);
        String cleo = person("Cleo Jones");
        UUID cleos = habit(cleo, "Run", START, DAILY);
        join(cleo, Lane.FITNESS, START, cleos);
        String dan = person("Dan Brown");
        join(dan, Lane.LEARNING, START, habit(dan, "Study", START, DAILY));
        String eve = person("Eve Hill"); // never joined
        habit(eve, "Run", START, DAILY);

        for (int day = 0; day < 9; day++) {
            LocalDate date = START.plusDays(day);
            if (List.of(0, 2, 4, 7).contains(day)) checkIn(ada, walk, date);
            for (int i = 0; i < 3; i++) if (day % 3 != 2 || i > 0) checkIn(ben, bens[i], date);
            if (day < 6) checkIn(cleo, cleos, date);
        }
        LocalDate now = START.plusDays(9);
        LeaderboardDTO board = leaderboard.lane(ada, HUSS, null, 0, 20, now);
        assertEquals(Lane.FITNESS, board.lane());
        assertEquals(3, board.players());
        assertEquals(List.of("Ada", "Ben", "Cleo"), board.entries().stream().map(LeaderboardDTO.Entry::name).toList());
        assertEquals(List.of(1, 2, 3), board.entries().stream().map(LeaderboardDTO.Entry::rank).toList());
        assertEquals(List.of(100.0, 88.9, 66.7), board.entries().stream().map(LeaderboardDTO.Entry::percent).toList());
        assertEquals(List.of(4, 24, 6), board.entries().stream().map(LeaderboardDTO.Entry::completed).toList());
        assertEquals(List.of(true, false, false), board.entries().stream().map(LeaderboardDTO.Entry::you).toList());
        assertEquals(mine(ben, now).getScore().percent(), board.entries().get(1).percent());
        assertFalse(board.isFinal());
        assertEquals(new LeaderboardDTO.Me(3, 66.7, 6, 9, 0, 22.3), leaderboard.lane(cleo, HUSS, null, 0, 20, now).me());

        LeaderboardDTO other = leaderboard.lane(ada, HUSS, Lane.LEARNING, 0, 20, now);
        assertEquals(List.of("Dan"), other.entries().stream().map(LeaderboardDTO.Entry::name).toList());
        assertNull(other.me());
        LeaderboardDTO second = leaderboard.lane(cleo, HUSS, null, 1, 2, now);
        assertEquals(List.of("Cleo"), second.entries().stream().map(LeaderboardDTO.Entry::name).toList());
        assertEquals(2, second.pages());
        assertEquals(3, leaderboard.lane(cleo, HUSS, null, 0, 1, now).me().rank()); // also when they aren't on the page
        assertEquals(HttpStatus.FORBIDDEN, refused(() -> leaderboard.lane(eve, HUSS, null, 0, 20, now)));
        events.leave(ben, HUSS, now);
        assertEquals(List.of("Ada", "Cleo"), leaderboard.lane(ada, HUSS, null, 0, 20, now).entries().stream().map(LeaderboardDTO.Entry::name).toList());
    }

    @Test
    void sameScoreSameRankAndTheOrderStaysTheSame() {
        List<String> people = new ArrayList<>(List.of(ada, ben, person("Cleo Jones"), person("Dan Brown")));
        for (String who : people) {
            UUID id = habit(who, "Run", START, DAILY);
            join(who, Lane.WELLNESS, START, id);
            int days = who.equals(people.get(3)) ? 3 : 4;
            for (int day = 0; day < days; day++) checkIn(who, id, START.plusDays(day));
        }
        List<LeaderboardDTO.Entry> entries = leaderboard.lane(ada, HUSS, null, 0, 20, START.plusDays(5)).entries();
        assertEquals(List.of(1, 1, 1, 4), entries.stream().map(LeaderboardDTO.Entry::rank).toList());
        assertEquals("Dan", entries.getLast().name());
        assertEquals(entries.stream().map(LeaderboardDTO.Entry::name).toList(),
                leaderboard.lane(ben, HUSS, null, 0, 20, START.plusDays(5)).entries().stream().map(LeaderboardDTO.Entry::name).toList());
        assertNull(leaderboard.lane(ada, HUSS, null, 0, 20, START.plusDays(5)).me().toNext());
        assertEquals(20.0, leaderboard.lane(people.get(3), HUSS, null, 0, 20, START.plusDays(5)).me().toNext());
    }

    @Test
    void nobodyWinsByStoppingAfterAGoodStart() {
        UUID read = habit(ada, "Read", START, DAILY);
        join(ada, Lane.LEARNING, START, read);
        for (int day = 0; day < 5; day++) checkIn(ada, read, START.plusDays(day));
        assertEquals(1, leaderboard.lane(ada, HUSS, null, 0, 20, START.plusDays(5)).me().rank());
        habits.pause(ada, read, START.plusDays(5));
        LocalDate later = START.plusDays(20);
        LeaderboardDTO.Me me = leaderboard.lane(ada, HUSS, null, 0, 20, later).me();
        assertNull(me.rank());
        assertEquals(83.3, me.percent()); // the day the break began counted
        assertEquals(4, me.toRank()); // half of 20 days, and 6 have counted
        assertEquals(0, leaderboard.lane(ada, HUSS, null, 0, 20, later).ranked());
    }

    @Test
    void finalStandingsStay() {
        UUID read = habit(ada, "Read", START, DAILY);
        join(ada, Lane.LEARNING, START, read);
        for (int day = 0; day < 20; day++) checkIn(ada, read, START.plusDays(day));
        LocalDate after = END.plusDays(1);
        LeaderboardDTO end = leaderboard.lane(ada, HUSS, null, 0, 20, after);
        assertTrue(end.isFinal());
        assertEquals(66.7, end.me().percent());
        habits.deleteHabit(ada, read, after);
        assertEquals(HttpStatus.CONFLICT, refused(() -> events.leave(ada, HUSS, after)));
        assertEquals(end, leaderboard.lane(ada, HUSS, null, 0, 20, END.plusDays(90)));
        LiveEventDTO.Results results = event(ada, after).getResults();
        assertEquals(20, results.daysShownUp());
        assertEquals(1, results.players());
    }

    @Test
    void extendingItKeepsAvatarScoreAndQuests() {
        UUID read = habit(ada, "Read", START, DAILY);
        join(ada, Lane.LEARNING, START, read);
        for (int day = 0; day < 20; day++) checkIn(ada, read, START.plusDays(day));
        Participation before = mine(ada, START.plusDays(20));
        definitions.find(HUSS).orElseThrow().setDays(45);
        Participation longer = mine(ada, START.plusDays(20));
        assertEquals(before.getAvatar(), longer.getAvatar());
        assertEquals(before.getScore(), longer.getScore());
        assertEquals(before.getTarget(), longer.getTarget());
        assertEquals(before.getXpEarned(), longer.getXpEarned());
        assertEquals(before.getJourney(), longer.getJourney());
        assertEquals(45, longer.getCalendar().size());
        assertNotNull(checkIn(ada, read, END.plusDays(10)));
    }

    @Test
    void othersSeeAPlayerAndNothingMore() throws Exception {
        UUID read = habit(ada, "My private habit", START, DAILY);
        events.join(ada, HUSS, new ParticipationRequest(List.of(read), Lane.GROWTH, null), START);
        UUID bens = habit(ben, "Walk", START, DAILY);
        join(ben, Lane.GROWTH, START, bens);
        for (int day = 0; day < 5; day++) {
            checkIn(ada, read, START.plusDays(day));
            checkIn(ben, bens, START.plusDays(day));
        }
        LeaderboardDTO board = leaderboard.lane(ben, HUSS, null, 0, 20, START.plusDays(5));
        String text = json.writeValueAsString(board);
        for (String secret : List.of("Ada", "Lovelace", "Stone", ada, ben, "private", "@example.com", read.toString())) assertFalse(text.contains(secret), secret);
        assertTrue(board.entries().stream().anyMatch(entry -> entry.name().matches("Player \\d{4}")));
        assertEquals(board.entries().stream().filter(entry -> !entry.you()).findFirst().orElseThrow().name(), mine(ada, START).getDisplayName());

        assertEquals("Ada", events.change(ada, HUSS, new ParticipationRequest(null, null, true), START.plusDays(5)).getParticipation().getDisplayName());
        assertTrue(names(ben).contains("Ada"));
        UserBlock block = new UserBlock();
        block.setBlockerId(users.findByUsername(ada).getId());
        block.setBlockedId(users.findByUsername(ben).getId());
        blocks.save(block);
        assertFalse(names(ben).contains("Ada"));
    }

    @Test
    void oneAnswerAfterwards() {
        UUID read = habit(ada, "Read", START, DAILY);
        join(ada, Lane.LEARNING, START, read);
        assertEquals(HttpStatus.CONFLICT, refused(() -> events.feedback(ada, HUSS, "YES", END)));
        assertEquals(HttpStatus.BAD_REQUEST, refused(() -> events.feedback(ada, HUSS, "<b>", END.plusDays(1))));
        events.feedback(ada, HUSS, "A_BIT", END.plusDays(1));
        assertEquals("A_BIT", mine(ada, END.plusDays(2)).getFeedback());
        assertEquals(HttpStatus.NOT_FOUND, refused(() -> events.feedback(ben, HUSS, "YES", END.plusDays(1))));
    }

    @Test
    void visitsAreANumberAndNothingElse() throws Exception {
        LocalDate starts = LocalDate.now().minusDays(1);
        LiveEvents.Definition event = definitions.find(HUSS).orElseThrow();
        event.setStartsOn(starts);
        try {
            CompletableFuture.allOf(IntStream.range(0, 8).mapToObj(i -> CompletableFuture.runAsync(() ->
                    events.visited(HUSS, "LANDING", LocalDate.now()))).toArray(CompletableFuture[]::new)).join();
            assertEquals(8, visits.findAll().stream().filter(v -> v.getPage().equals("LANDING")).mapToLong(v -> v.getVisits()).sum());
            mvc.perform(post("/api/v1/events/open/huss-mode/visits?page=ENTRY")).andExpect(status().isOk());
            mvc.perform(post("/api/v1/events/open/huss-mode/visits?page=ANYTHING")).andExpect(status().isBadRequest());
            mvc.perform(post("/api/v1/events/open/other/visits?page=ENTRY")).andExpect(status().isNotFound());
        } finally {
            event.setStartsOn(START);
        }
    }

    @Test
    void everythingElseNeedsAnAccount() throws Exception {
        String path = "/api/v1/events/huss-mode";
        for (var request : List.of(get(path + "/leaderboard"), put(path + "/participation"), put(path + "/participation/avatar"),
                put(path + "/participation/feedback?answer=YES"))) {
            mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is(oneOf(401, 403)));
        }
        mvc.perform(get("/api/v1/events/open")).andExpect(status().isOk()).andExpect(content().string(not(containsString("participation\":{"))));
    }

    @Test
    void lanesFollowTheCategories() {
        assertEquals(Lane.WELLNESS, Lane.of(HabitCategory.ADDICTION_AND_RECOVERY)); // which one exactly is nobody's business
        for (HabitCategory category : HabitCategory.values()) assertNotNull(Lane.of(category));
        assertEquals(Lane.GROWTH, Lane.of(null));
    }

    /* ---------- Helpers ---------- */

    private List<String> names(String viewer) {
        return leaderboard.lane(viewer, HUSS, null, 0, 20, START.plusDays(5)).entries().stream().map(LeaderboardDTO.Entry::name).toList();
    }

    private static Set<Object> questsOf(EventNewsDTO news) {
        return new HashSet<>(news.quests().stream().map(EventNewsDTO.Won::quest).toList());
    }

    private void reflect(String username, LocalDate today) {
        WeeklyReflectionRequest request = new WeeklyReflectionRequest();
        request.setWeekStart(WeeklyReviewService.reviewWeek(today));
        request.setFocus("Go on");
        reviews.save(username, request, today, ZoneId.of("UTC"));
    }

    private void move(UUID habit, LocalDate from, LocalDate to, LocalDate today) {
        RescheduleRequest request = new RescheduleRequest();
        request.setDate(from);
        request.setTo(to);
        habits.reschedule(ada, habit, request, today);
    }

    private static SkipRequest skipOn(LocalDate date) {
        SkipRequest skip = new SkipRequest();
        skip.setDate(date);
        return skip;
    }

    private Participation join(String username, Lane lane, LocalDate today, UUID... ids) {
        return events.join(username, HUSS, new ParticipationRequest(List.of(ids), lane, true), today).getParticipation();
    }

    private Participation change(String username, LocalDate today, Lane lane, UUID... ids) {
        return events.change(username, HUSS, new ParticipationRequest(ids.length == 0 ? null : List.of(ids), lane, null), today).getParticipation();
    }

    private Map<Slot, AvatarItem> dress(String username, LocalDate today, Map<Slot, String> choices) {
        return events.dress(username, HUSS, choices, today).getParticipation().getAvatar().look();
    }

    private LiveEventDTO event(String username, LocalDate today) {
        return events.mine(username, today).getFirst();
    }

    private Participation mine(String username, LocalDate today) {
        return event(username, today).getParticipation();
    }

    private int xp(String username) {
        return users.findByUsername(username).getXp();
    }

    private EventNewsDTO checkIn(String username, UUID id, LocalDate day) {
        CheckInRequest request = new CheckInRequest();
        request.setHabitId(id);
        return habits.checkInToHabit(username, request, day).getData().getReward().getEvent();
    }

    private UUID habit(String username, String title, LocalDate today, DayOfWeek... days) {
        return habits.createHabit(username, plan(title, days), today).getData().getHabitId();
    }

    private static HabitPlanRequest plan(String title, DayOfWeek... days) {
        HabitPlanRequest plan = new HabitPlanRequest();
        plan.setTitle(title);
        plan.setScheduledDays(EnumSet.copyOf(List.of(days)));
        return plan;
    }

    private static HttpStatus refused(Runnable action) {
        return assertThrows(ApiException.class, action::run).getStatus();
    }

    private String person(String name) {
        UserEntity user = new UserEntity();
        user.setUsername("p" + UUID.randomUUID().toString().substring(0, 8));
        user.setName(name);
        user.setEmail(user.getUsername() + "@example.com");
        return users.save(user).getUsername();
    }
}
