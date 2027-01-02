package com.johnson.habit.service;

import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.dto.event.EventNewsDTO;
import com.johnson.habit.dto.event.LiveEventDTO;
import com.johnson.habit.dto.event.ParticipationRequest;
import com.johnson.habit.dto.event.LiveEventDTO.DayState;
import com.johnson.habit.dto.event.LiveEventDTO.Participation;
import com.johnson.habit.dto.event.LiveEventDTO.Progress;
import com.johnson.habit.dto.event.LiveEventDTO.Status;
import com.johnson.habit.dto.habit.CheckInRequest;
import com.johnson.habit.dto.habit.HabitPlanRequest;
import com.johnson.habit.dto.reward.AchievementDTO;
import com.johnson.habit.dto.reward.RewardDTO;
import com.johnson.habit.entity.enums.Lane;
import com.johnson.habit.entity.enums.Quest;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;

import static com.johnson.habit.entity.enums.Quest.*;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** HUSS MODE runs from Monday 1 June 2026 in these tests. The one called "now" is on whenever they run. */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:events;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "live-events.list.huss-mode.name=HUSS MODE", "live-events.list.huss-mode.description=Show up.", "live-events.list.huss-mode.theme=huss",
        "live-events.list.huss-mode.condition=Showed up.", "live-events.list.huss-mode.starts-on=2026-06-01", "live-events.list.huss-mode.days=7",
        "live-events.list.huss-mode.quests.show-up=5", "live-events.list.huss-mode.quests.all-in=5", "live-events.list.huss-mode.quests.comeback=10",
        "live-events.list.huss-mode.quests.halfway=20", "live-events.list.huss-mode.quests.finish=50",
        "live-events.list.now.name=Now", "live-events.list.now.description=On now.", "live-events.list.now.theme=huss",
        "live-events.list.now.condition=Took part.", "live-events.list.now.days=9", "live-events.list.now.quests.show-up=1"})
@AutoConfigureMockMvc
class LiveEventTests {
    private static final String HUSS = "huss-mode";
    private static final LocalDate MON = LocalDate.of(2026, 6, 1);
    private static final LocalDate SUN = MON.plusDays(6);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired HabitService habits;
    @Autowired LiveEventService events;
    @Autowired LiveEvents definitions;
    @Autowired RewardService rewards;
    @Autowired UserRepository users;

    private String ada;
    private String adaToken;
    private String ben;
    private String benToken;

    @DynamicPropertySource
    static void now(DynamicPropertyRegistry properties) {
        properties.add("live-events.list.now.starts-on", () -> LocalDate.now().minusDays(3).toString());
    }

    @BeforeEach
    void twoPeople() throws Exception {
        String run = UUID.randomUUID().toString().substring(0, 8);
        ada = "ada" + run;
        ben = "ben" + run;
        adaToken = signUp(ada);
        benToken = signUp(ben);
    }

    @AfterEach
    void sevenDaysAgain() {
        definitions.find(HUSS).orElseThrow().setDays(7);
    }

    @Test
    void itIsUpcomingThenActiveThenOver() {
        UUID id = habit(ada, "Read", MON.minusDays(3), DayOfWeek.values());
        assertEquals(LiveEvents.Status.UPCOMING, huss(ada, MON.minusDays(1)).getStatus());
        assertEquals(HttpStatus.CONFLICT, refused(() -> join(ada, HUSS, MON.minusDays(1))));
        assertNull(checkIn(ada, id, MON.minusDays(1)).getEvent());

        LiveEventDTO first = huss(ada, MON);
        assertEquals(LiveEvents.Status.ACTIVE, first.getStatus());
        assertEquals(MON, first.getStartsOn());
        assertEquals(SUN, first.getEndsOn());
        assertEquals(List.of(SHOW_UP, ALL_IN, COMEBACK, HALFWAY, FINISH), first.getQuests().stream().map(LiveEventDTO.Offer::quest).toList());
        assertEquals(LiveEvents.Status.ACTIVE, huss(ada, SUN).getStatus());

        LocalDate after = SUN.plusDays(1);
        assertEquals(LiveEvents.Status.ENDED, huss(ada, after).getStatus());
        assertEquals(HttpStatus.CONFLICT, refused(() -> join(ada, HUSS, after)));
        assertEquals(LiveEvents.Status.EXPIRED, definitions.find(HUSS).orElseThrow().status(SUN.plusDays(8)));
        assertTrue(events.open(SUN.plusDays(7)).stream().anyMatch(event -> event.getId().equals(HUSS)));
        assertTrue(events.open(SUN.plusDays(8)).stream().noneMatch(event -> event.getId().equals(HUSS)));
        assertEquals(HttpStatus.NOT_FOUND, refused(() -> events.join(ada, "party", new ParticipationRequest(null, null, null), MON)));
    }

    @Test
    void sevenDaysTakeFiveAndEveryQuestPaysOnce() {
        UUID id = habit(ada, "Read", MON, DayOfWeek.values());
        Participation joined = join(ada, HUSS, MON).getParticipation();
        assertEquals(Status.UNDER_WAY, joined.getStatus());
        assertEquals(5, joined.getTarget());
        assertEquals(7, joined.getRemaining());
        assertEquals(List.of(new Progress(SHOW_UP, 0, 1, 5, false), new Progress(ALL_IN, 0, 1, 5, false)), joined.getToday());
        assertEquals(List.of(new Progress(HALFWAY, 0, 3, 20, false), new Progress(FINISH, 0, 5, 50, false)), joined.getJourney());

        RewardDTO monday = checkIn(ada, id, MON);
        assertEquals(20, monday.getXp()); // 10 for the session and 5 for each quest
        assertEquals(won(SHOW_UP, 5, ALL_IN, 5), monday.getEvent().quests());
        assertEquals(List.of(1, 5), List.of(monday.getEvent().done(), monday.getEvent().target()));
        assertFalse(monday.getEvent().completed());
        assertTrue(mine(ada, MON).getToday().stream().allMatch(Progress::completed));
        checkIn(ada, id, MON.plusDays(1));
        assertEquals(won(SHOW_UP, 5, ALL_IN, 5, HALFWAY, 20), checkIn(ada, id, MON.plusDays(2)).getEvent().quests());
        assertEquals(List.of(), badges(ada));
        assertEquals(2, checkIn(ada, id, MON.plusDays(3)).getNewLevel()); // 40 from sessions, 60 from quests
        RewardDTO fifth = checkIn(ada, id, MON.plusDays(4));
        assertTrue(fifth.getEvent().completed());
        assertEquals(70, fifth.getXp());
        assertEquals(List.of(HUSS), badges(ada));

        // The days after that still have quests, but nothing is finished twice.
        EventNewsDTO sixth = checkIn(ada, id, MON.plusDays(5)).getEvent();
        assertFalse(sixth.completed());
        assertEquals(won(SHOW_UP, 5, ALL_IN, 5), sixth.quests());
        Participation end = mine(ada, MON.plusDays(5));
        assertEquals(6, end.getDone());
        assertEquals(14, end.getQuestsCompleted());
        assertEquals(6 * 10 + 20 + 50, end.getXpEarned());
        assertEquals(60 + end.getXpEarned(), xp(ada));
    }

    @Test
    void afterwardsTheResultStaysWhateverHappensToTheHabit() {
        UUID id = habit(ada, "Read", MON, DayOfWeek.values());
        join(ada, HUSS, MON);
        for (int day = 0; day < 5; day++) checkIn(ada, id, MON.plusDays(day));
        int xp = xp(ada);
        habits.deleteHabit(ada, id, SUN);
        Participation later = mine(ada, MON.plusDays(200));
        assertEquals(Status.COMPLETED, later.getStatus());
        assertEquals(5, later.getDone());
        assertEquals(List.of(), later.getToday());
        assertEquals(0, later.getRemaining());
        assertEquals(xp, xp(ada));
        assertEquals(List.of(HUSS), badges(ada));
        assertEquals(HttpStatus.CONFLICT, refused(() -> events.leave(ada, HUSS, SUN)));
        assertEquals(List.of(), badges(ben));
    }

    @Test
    void someoneWhoDoesNotGetThereKeepsWhatTheyEarned() {
        UUID id = habit(ada, "Read", MON, DayOfWeek.values());
        join(ada, HUSS, MON);
        checkIn(ada, id, MON);
        LocalDate after = SUN.plusDays(1);
        assertNull(checkIn(ada, id, after).getEvent()); // too late for the event, fine for the habit
        Participation over = mine(ada, after);
        assertEquals(Status.ENDED, over.getStatus());
        assertEquals(1, over.getDone());
        assertEquals(10, over.getXpEarned());
        assertEquals(DayState.SHOWED_UP, over.getCalendar().getFirst().state());
        assertEquals(DayState.MISSED, over.getCalendar().get(1).state());
        assertEquals(30, xp(ada));
    }

    @Test
    void extendingKeepsEverythingAndGivesMoreTime() {
        UUID id = habit(ada, "Read", MON, DayOfWeek.values());
        UUID bens = habit(ben, "Walk", MON, DayOfWeek.values());
        join(ada, HUSS, MON);
        join(ben, HUSS, MON);
        for (int day = 0; day < 5; day++) checkIn(ada, id, MON.plusDays(day));
        for (int day = 0; day < 3; day++) checkIn(ben, bens, MON.plusDays(day));
        Participation adaBefore = mine(ada, SUN);
        Participation benBefore = mine(ben, SUN);
        assertEquals(Status.ENDED, mine(ben, SUN.plusDays(1)).getStatus());

        definitions.find(HUSS).orElseThrow().setDays(10);
        LiveEventDTO longer = huss(ben, SUN);
        assertEquals(MON.plusDays(9), longer.getEndsOn());
        assertEquals(10, longer.getParticipation().getCalendar().size());
        assertEquals(benBefore.getDone(), longer.getParticipation().getDone());
        assertEquals(benBefore.getTarget(), longer.getParticipation().getTarget());
        assertEquals(benBefore.getXpEarned(), longer.getParticipation().getXpEarned());
        assertEquals(benBefore.getJourney(), longer.getParticipation().getJourney());
        Participation adaNow = mine(ada, SUN);
        assertEquals(Status.COMPLETED, adaNow.getStatus());
        assertEquals(adaBefore.getCompletedOn(), adaNow.getCompletedOn());
        assertEquals(adaBefore.getQuestsCompleted(), adaNow.getQuestsCompleted());

        // The new days count, and nothing that was earned is earned again.
        assertEquals(won(SHOW_UP, 5, ALL_IN, 5, COMEBACK, 10), checkIn(ben, bens, SUN.plusDays(1)).getEvent().quests());
        assertTrue(checkIn(ben, bens, SUN.plusDays(2)).getEvent().completed());
        assertEquals(List.of(HUSS), badges(ben));
        assertFalse(checkIn(ada, id, SUN.plusDays(1)).getEvent().completed());
        assertEquals(List.of(HUSS), badges(ada));
    }

    @Test
    void joiningLateGivesAGoalThatFitsAndClosesBeforeTheLastDay() {
        UUID id = habit(ada, "Read", MON, DayOfWeek.values());
        checkIn(ada, id, MON);
        LocalDate fri = MON.plusDays(4);
        Participation late = join(ada, HUSS, fri).getParticipation();
        assertEquals(2, late.getTarget()); // of the 3 days that are left
        assertEquals(0, late.getDone()); // Monday was before joining
        assertEquals(List.of(DayState.BEFORE, DayState.BEFORE, DayState.BEFORE, DayState.BEFORE, DayState.TODAY, DayState.AHEAD, DayState.AHEAD),
                late.getCalendar().stream().map(LiveEventDTO.Day::state).toList());
        checkIn(ada, id, fri);
        assertTrue(checkIn(ada, id, fri.plusDays(1)).getEvent().completed());

        habit(ben, "Walk", MON, DayOfWeek.values());
        assertEquals(HttpStatus.CONFLICT, refused(() -> join(ben, HUSS, SUN)));
        assertEquals(2, join(ben, HUSS, SUN.minusDays(1)).getParticipation().getTarget());
    }

    @Test
    void whatWasDoneTodayBeforeJoiningCounts() {
        UUID id = habit(ada, "Read", MON, DayOfWeek.values());
        assertNull(checkIn(ada, id, MON).getEvent());
        Participation joined = join(ada, HUSS, MON).getParticipation();
        assertEquals(1, joined.getDone());
        assertEquals(6, joined.getRemaining());
        assertEquals(20, xp(ada));
    }

    @Test
    void joiningNeedsEnoughPlannedDaysOfOnesOwn() {
        habit(ben, "Secret", MON, DayOfWeek.values());
        assertEquals(HttpStatus.BAD_REQUEST, refused(() -> join(ada, HUSS, MON)));
        habit(ada, "Call home", MON, DayOfWeek.SUNDAY);
        assertEquals(HttpStatus.BAD_REQUEST, refused(() -> join(ada, HUSS, MON)));
        habit(ada, "Gym", MON, DayOfWeek.WEDNESDAY);
        Participation joined = join(ada, HUSS, MON).getParticipation();
        assertEquals(2, joined.getTarget());
        assertEquals(List.of(), joined.getToday()); // a rest day asks for nothing
        assertEquals(List.of(DayState.REST, DayState.REST, DayState.AHEAD, DayState.REST, DayState.REST, DayState.REST, DayState.AHEAD),
                joined.getCalendar().stream().map(LiveEventDTO.Day::state).toList());
        assertEquals(DayState.REST, mine(ada, MON.plusDays(1)).getCalendar().getFirst().state());
    }

    @Test
    void goingAllInMeansEverythingPlannedOrTheFullSession() {
        UUID read = habit(ada, "Read", MON, DayOfWeek.values());
        join(ada, HUSS, MON);
        CheckInRequest small = request(read);
        small.setMinimum(true);
        RewardDTO reward = habits.checkInToHabit(ada, small, MON).getData().getReward();
        assertEquals(won(SHOW_UP, 5), reward.getEvent().quests());
        assertEquals(10, reward.getXp());
        reward = checkIn(ada, read, MON); // the same session, now in full
        assertEquals(won(ALL_IN, 5), reward.getEvent().quests());
        assertEquals(1, reward.getEvent().done());

        UUID walk = habit(ben, "Walk", MON, DayOfWeek.values());
        UUID call = habit(ben, "Call", MON, DayOfWeek.values());
        join(ben, HUSS, MON);
        assertEquals(won(SHOW_UP, 5), checkIn(ben, walk, MON).getEvent().quests());
        assertEquals(new Progress(ALL_IN, 1, 2, 5, false), mine(ben, MON).getToday().get(1));
        assertEquals(won(ALL_IN, 5), checkIn(ben, call, MON).getEvent().quests());
        // A habit that isn't part of it doesn't change anything.
        UUID more = habit(ben, "Stretch", MON, DayOfWeek.values());
        assertTrue(mine(ben, MON).getToday().get(1).completed());
        assertEquals(List.of(), checkIn(ben, more, MON).getEvent().quests());
    }

    @Test
    void pickingAMissedHabitBackUpIsItsOwnQuest() {
        UUID id = habit(ada, "Read", MON, DayOfWeek.values());
        join(ada, HUSS, MON);
        checkIn(ada, id, MON);
        LocalDate wed = MON.plusDays(2);
        assertEquals(new Progress(COMEBACK, 0, 1, 10, false), mine(ada, wed).getToday().get(2));
        assertEquals(won(SHOW_UP, 5, ALL_IN, 5, COMEBACK, 10), checkIn(ada, id, wed).getEvent().quests());
        assertTrue(mine(ada, wed).getToday().get(2).completed());
        assertEquals(2, mine(ada, wed.plusDays(1)).getToday().size());
    }

    @Test
    void undoingTakesBackTodayAndItsXpButNoEarlierDay() {
        UUID id = habit(ada, "Read", MON, DayOfWeek.values());
        join(ada, HUSS, MON);
        for (int day = 0; day < 4; day++) checkIn(ada, id, MON.plusDays(day));
        int before = xp(ada);
        LocalDate fri = MON.plusDays(4);
        for (int again = 0; again < 3; again++) {
            assertTrue(checkIn(ada, id, fri).getEvent().completed());
            assertEquals(before + 70, xp(ada));
            habits.undoCheckIn(ada, id, fri);
            assertEquals(before, xp(ada));
            assertEquals(List.of(), badges(ada));
            assertEquals(4, mine(ada, fri).getDone());
            assertEquals(Status.UNDER_WAY, mine(ada, fri).getStatus());
        }
        checkIn(ada, id, fri);
        checkIn(ada, id, fri.plusDays(1));
        habits.undoCheckIn(ada, id, fri.plusDays(1));
        assertEquals(List.of(HUSS), badges(ada)); // finished yesterday
        assertEquals(before + 70, xp(ada));
    }

    @Test
    void undoingOneOfTwoOnlyTakesBackWhatNoLongerHolds() {
        UUID read = habit(ada, "Read", MON, DayOfWeek.values());
        UUID walk = habit(ada, "Walk", MON, DayOfWeek.values());
        join(ada, HUSS, MON);
        checkIn(ada, read, MON);
        checkIn(ada, walk, MON);
        assertEquals(30, xp(ada));
        habits.undoCheckIn(ada, walk, MON);
        assertEquals(15, xp(ada));
        assertEquals(1, mine(ada, MON).getDone());
        assertFalse(mine(ada, MON).getToday().get(1).completed());
    }

    @Test
    void leavingAndComingBackContinuesWithoutPayingTwice() {
        UUID id = habit(ada, "Read", MON, DayOfWeek.values());
        join(ada, HUSS, MON);
        checkIn(ada, id, MON);
        events.leave(ada, HUSS, MON);
        assertNull(huss(ada, MON).getParticipation());
        assertEquals(HttpStatus.NOT_FOUND, refused(() -> events.leave(ada, HUSS, MON)));
        assertNull(checkIn(ada, id, MON.plusDays(1)).getEvent());
        assertEquals(30, xp(ada));

        Participation back = join(ada, HUSS, MON.plusDays(2)).getParticipation();
        assertEquals(MON, back.getJoinedOn());
        assertEquals(1, back.getDone());
        assertEquals(5, back.getTarget());
        assertEquals(10, back.getXpEarned());
        assertEquals(30, xp(ada));
        assertEquals(HttpStatus.CONFLICT, refused(() -> join(ada, HUSS, MON.plusDays(2))));
    }

    @Test
    void changingThePlanDoesNotMoveTheGoal() {
        UUID id = habit(ada, "Read", MON, DayOfWeek.values());
        join(ada, HUSS, MON);
        checkIn(ada, id, MON);
        habits.pause(ada, id, MON.plusDays(1));
        Participation paused = mine(ada, MON.plusDays(1));
        assertEquals(5, paused.getTarget());
        assertEquals(Status.UNDER_WAY, paused.getStatus());
        assertEquals(0, paused.getRemaining());
        assertEquals(DayState.REST, paused.getCalendar().get(1).state());
    }

    @Test
    void doingEverythingAtTheSameMomentCountsOnce() throws Exception {
        UUID id = habit(ada, "Read", MON, DayOfWeek.values());
        assertEquals(1, atOnce(() -> join(ada, HUSS, MON)));
        assertEquals(1, atOnce(() -> checkIn(ada, id, MON)));
        assertEquals(20, xp(ada));
        assertEquals(2, mine(ada, MON).getQuestsCompleted());
    }

    @Test
    void visitorsSeeTheEventAndNothingElse() throws Exception {
        mvc.perform(get("/api/v1/events/open")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("now"))
                .andExpect(jsonPath("$.data[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.data[*].participation", everyItem(nullValue())));
        for (var request : List.of(get("/api/v1/events"), delete("/api/v1/events/now/participation"), post("/api/v1/events/now/participation"))) {
            mvc.perform(request).andExpect(status().is(oneOf(401, 403)));
        }
    }

    @Test
    void takingPartOverHttpIsPrivateAndIgnoresMadeUpProgress() throws Exception {
        UUID id = habits.createHabit(ada, plan("Read", DayOfWeek.values()), LocalDate.now()).getData().getHabitId();
        String path = "/api/v1/events/now/participation";
        mvc.perform(post(path).header("Authorization", "Bearer " + adaToken).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"habitIds\":[\"" + id + "\"],\"lane\":\"LEARNING\",\"done\":99,\"xpEarned\":5000,\"completedOn\":\"2026-01-01\",\"username\":\"" + ben + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.participation.done").value(0))
                .andExpect(jsonPath("$.data.participation.xpEarned").value(0))
                .andExpect(jsonPath("$.data.participation.completedOn").isEmpty())
                .andExpect(content().string(not(containsString("Read"))));
        assertEquals(0, xp(ada));
        mvc.perform(get("/api/v1/events").header("Authorization", "Bearer " + benToken))
                .andExpect(jsonPath("$.data[*].participation", everyItem(nullValue())));
        mvc.perform(delete(path).header("Authorization", "Bearer " + benToken)).andExpect(status().isNotFound());
        mvc.perform(delete(path).header("Authorization", "Bearer " + adaToken)).andExpect(status().isOk());
    }

    @Test
    void anIncompleteEventStopsTheServerFromStarting() {
        LiveEvents wrong = new LiveEvents();
        LiveEvents.Definition event = new LiveEvents.Definition();
        wrong.getList().put("x", event);
        assertThrows(IllegalStateException.class, wrong::check);
        event.setName("X");
        event.setDescription("X");
        event.setTheme("huss");
        event.setCondition("X");
        event.setStartsOn(MON);
        event.setDays(14);
        event.getQuests().put(SHOW_UP, 5);
        wrong.check();
        event.setDays(1);
        assertThrows(IllegalStateException.class, wrong::check);
    }

    /** How many of six simultaneous tries went through. */
    private static int atOnce(Runnable action) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(6);
        List<Future<Boolean>> tries = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            tries.add(pool.submit(() -> {
                try {
                    action.run();
                    return true;
                } catch (ApiException already) {
                    return false;
                }
            }));
        }
        int worked = 0;
        for (Future<Boolean> attempt : tries) if (attempt.get(20, TimeUnit.SECONDS)) worked++;
        pool.shutdown();
        return worked;
    }

    /** With all of their habits, up to three. */
    private LiveEventDTO join(String username, String event, LocalDate today) {
        List<UUID> own = habits.getActiveHabits(username, today).getData().stream().map(HabitDTO::getHabitId).limit(3).toList();
        return events.join(username, event, new ParticipationRequest(own, Lane.LEARNING, true), today);
    }

    /** Pairs of a quest and its XP. */
    private static List<EventNewsDTO.Won> won(Object... pairs) {
        List<EventNewsDTO.Won> won = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) won.add(new EventNewsDTO.Won((Quest) pairs[i], (int) pairs[i + 1]));
        return won;
    }

    private int xp(String username) {
        return users.findByUsername(username).getXp();
    }

    private LiveEventDTO huss(String username, LocalDate today) {
        return events.mine(username, today).stream().filter(event -> event.getId().equals(HUSS)).findFirst().orElseThrow();
    }

    private Participation mine(String username, LocalDate today) {
        return huss(username, today).getParticipation();
    }

    /** Only the events among them. */
    private List<String> badges(String username) {
        return rewards.achievements(username, MON).stream().map(AchievementDTO::getId).filter(HUSS::equals).toList();
    }

    private RewardDTO checkIn(String username, UUID id, LocalDate day) {
        return habits.checkInToHabit(username, request(id), day).getData().getReward();
    }

    private static CheckInRequest request(UUID id) {
        CheckInRequest request = new CheckInRequest();
        request.setHabitId(id);
        return request;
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

    private String signUp(String username) throws Exception {
        String body = """
                {"username":"%s","password":"pw","email":"%s@example.com","dateOfBirth":"2000-01-01","gender":"FEMALE","firstName":"A","lastName":"B"}
                """.formatted(username, username);
        return json.readTree(mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("accessToken").asString();
    }
}
