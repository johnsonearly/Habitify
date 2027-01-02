package com.johnson.habit;

import com.johnson.habit.auth.util.ClientDate;
import com.johnson.habit.dto.HabitDTO;
import com.johnson.habit.dto.habit.CheckInRequest;
import com.johnson.habit.dto.habit.HabitPlanRequest;
import com.johnson.habit.dto.habit.RescheduleRequest;
import com.johnson.habit.dto.habit.SkipRequest;
import com.johnson.habit.dto.reward.AchievementDTO;
import com.johnson.habit.dto.reward.ChallengeDTO;
import com.johnson.habit.dto.reward.RewardDTO;
import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.Milestone;
import com.johnson.habit.entity.UserBadge;
import com.johnson.habit.entity.enums.Achievement;
import com.johnson.habit.entity.enums.MissReason;
import com.johnson.habit.repository.UserBadgeRepository;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.AchievementCatchUp;
import com.johnson.habit.service.HabitService;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Drives the real HTTP endpoints, security filter included, against an in-memory database. */
@SpringBootTest
@AutoConfigureMockMvc
class HabitApiTests {
    private static final String HABIT = "/api/v1/habit";
    private static final String GROUP = "/api/v1/group";
    private static final LocalDate MON = LocalDate.of(2026, 6, 1);
    private static final String ALL_DAYS =
            "[\"MONDAY\",\"TUESDAY\",\"WEDNESDAY\",\"THURSDAY\",\"FRIDAY\",\"SATURDAY\",\"SUNDAY\"]";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired HabitService habits;
    @Autowired UserRepository users;
    @Autowired UserBadgeRepository badges;
    @Autowired AchievementCatchUp catchUp;

    private String ada;     // access tokens
    private String ben;
    private String adaName;

    @DynamicPropertySource
    static void fakeGemini(DynamicPropertyRegistry registry) throws IOException {
        String description = "Read quietly somewhere comfortable. ".repeat(12); // longer than 255 characters
        StringJoiner stages = new StringJoiner(",");
        int[][] ranges = {{1, 14, 10}, {15, 30, 15}, {31, 60, 20}, {61, 90, 30}};
        for (int[] r : ranges) {
            stages.add("""
                    {"title":"Stage from %d","description":"%s","startDay":%d,"endDay":%d,"dailyTarget":%d,"targetUnit":"minutes"}
                    """.formatted(r[0], description, r[0], r[1], r[2]).trim());
        }
        String habit = "{\"habitTitle\":\"Drafted title\",\"habitDescription\":\"Read a little.\",\"category\":\"LEARNING_EDUCATION\",\"milestones\":[" + stages + "]}";
        byte[] body = new ObjectMapper().writeValueAsBytes(
                Map.of("candidates", List.of(Map.of("content", Map.of("parts", List.of(Map.of("text", habit)))))));
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        registry.add("gemini.api.url", () -> "http://localhost:" + server.getAddress().getPort() + "/");
    }

    @BeforeEach
    void signUpTwoPeople() throws Exception {
        String run = UUID.randomUUID().toString().substring(0, 8);
        adaName = "ada" + run;
        ada = signUp(adaName, "Ada");
        ben = signUp("ben" + run, "Ben");
    }

    // ---- creating, reading, updating

    @Test
    void createsAHabitWithItsPlanAndNoSquad() throws Exception {
        call(ada, post(HABIT + "/create-habit"), plan("Read", ALL_DAYS, """
                ,"targetMinutes":20,"preferredTime":"MORNING","cue":" finish breakfast ","location":"at home",
                "backupPlan":"read one page","category":"LEARNING_EDUCATION"
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.habitId").isNotEmpty())
                .andExpect(jsonPath("$.data.title").value("Read"))
                .andExpect(jsonPath("$.data.cue").value("finish breakfast"))
                .andExpect(jsonPath("$.data.targetMinutes").value(20))
                .andExpect(jsonPath("$.data.scheduledDays", hasSize(7)))
                .andExpect(jsonPath("$.data.plannedToday").value(true))
                .andExpect(jsonPath("$.data.groupId").isEmpty());
        call(ada, get(HABIT + "/my-active-habit"), null).andExpect(jsonPath("$.data", hasSize(1)));
        call(ada, get(GROUP + "/mine"), null).andExpect(jsonPath("$.data", empty()));
    }

    @Test
    void rejectsPlansWithoutAnActionOrDays() throws Exception {
        call(ada, post(HABIT + "/create-habit"), plan("  ", ALL_DAYS, "")).andExpect(status().isBadRequest());
        call(ada, post(HABIT + "/create-habit"), plan("Read", "[]", "")).andExpect(status().isBadRequest());
        call(ada, post(HABIT + "/create-habit"), plan("Read", "[\"FUNDAY\"]", "")).andExpect(status().isBadRequest());
        call(ada, post(HABIT + "/create-habit"), plan("Read", ALL_DAYS, ",\"targetMinutes\":-5")).andExpect(status().isBadRequest());
    }

    @Test
    void updatesAreSaved() throws Exception {
        String id = create(ada, "Read", "");
        call(ada, put(HABIT + "/update-habit/" + id), plan("Read fiction", ALL_DAYS, ",\"targetMinutes\":10,\"cue\":\"get home\""))
                .andExpect(status().isOk());
        call(ada, get(HABIT + "/get-habit/" + id), null)
                .andExpect(jsonPath("$.data.title").value("Read fiction"))
                .andExpect(jsonPath("$.data.targetMinutes").value(10))
                .andExpect(jsonPath("$.data.cue").value("get home"));
    }

    @Test
    void stoppingAHabitHidesItButKeepsItsProgress() throws Exception {
        String id = create(ada, "Read", "");
        checkIn(ada, id).andExpect(status().isOk());
        call(ada, put(HABIT + "/" + id + "/archive"), null).andExpect(status().isOk());
        call(ada, get(HABIT + "/my-active-habit"), null).andExpect(jsonPath("$.data", empty()));
        call(ada, get(HABIT + "/stats"), null)
                .andExpect(jsonPath("$.data.activeHabits").value(0))
                .andExpect(jsonPath("$.data.last7Days.completed").value(1));
        checkIn(ada, id).andExpect(status().isConflict());
    }

    // ---- check-ins

    @Test
    void aCheckInIsSavedOnceAndRewardedOnce() throws Exception {
        String id = create(ada, "Read", "");
        checkIn(ada, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.completedToday").value(true))
                .andExpect(jsonPath("$.data.streak").value(1));
        checkIn(ada, id).andExpect(status().isConflict());
        call(ada, get("/api/v1/user/profile"), null)
                .andExpect(jsonPath("$.data.xp").value(10))
                .andExpect(jsonPath("$.data.level").value(1))
                .andExpect(jsonPath("$.data.xpIntoLevel").value(10))
                .andExpect(jsonPath("$.data.totalPoints").doesNotExist());
        call(ada, get(HABIT + "/stats"), null)
                .andExpect(jsonPath("$.data.plannedToday").value(1))
                .andExpect(jsonPath("$.data.checkedInToday").value(1));
    }

    @Test
    void simultaneousCheckInsRecordOnce() throws Exception {
        String id = create(ada, "Read", "");
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            List<Callable<Integer>> taps = Collections.nCopies(6,
                    () -> checkIn(ada, id).andReturn().getResponse().getStatus());
            List<Integer> results = new ArrayList<>();
            for (Future<Integer> f : pool.invokeAll(taps)) results.add(f.get());
            assertEquals(1, Collections.frequency(results, 200), results.toString());
            assertEquals(5, Collections.frequency(results, 409), results.toString());
        }
        assertEquals(10, users.findByUsername(adaName).getXp());
    }

    @Test
    void theSmallVersionIsRecordedAsThatAndCanStillBecomeAFullSession() throws Exception {
        String id = create(ada, "Read", ",\"minimumAction\":\"read one page\"");
        String small = "{\"habitId\":\"" + id + "\",\"minimum\":true}";
        call(ada, post(HABIT + "/check-in"), small).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.completedToday").value(false))
                .andExpect(jsonPath("$.data.todayStatus").value("MINIMUM"))
                .andExpect(jsonPath("$.data.last7Days.completed").value(0))
                .andExpect(jsonPath("$.data.last7Days.minimum").value(1));
        call(ada, post(HABIT + "/check-in"), small).andExpect(status().isConflict());
        call(ada, get("/api/v1/user/profile"), null).andExpect(jsonPath("$.data.xp").value(5));

        // Upgrading adds only the difference, so the day is worth the same as any full session.
        checkIn(ada, id).andExpect(status().isOk()).andExpect(jsonPath("$.data.completedToday").value(true))
                .andExpect(jsonPath("$.data.last7Days.minimum").value(0));
        call(ada, get("/api/v1/user/profile"), null).andExpect(jsonPath("$.data.xp").value(10));
        call(ada, post(HABIT + "/check-in"), small).andExpect(status().isConflict());
    }

    @Test
    void aCheckInThatWaitedForAConnectionOnlyCountsOnItsOwnDay() throws Exception {
        String id = create(ada, "Read", "");
        LocalDate today = habits.getActiveHabits(adaName, LocalDate.now()).getData().getFirst().getStartDate();
        String body = "{\"habitId\":\"" + id + "\",\"date\":\"%s\"}";

        call(ada, post(HABIT + "/check-in"), body.formatted(today.minusDays(1))).andExpect(status().isBadRequest());
        call(ada, post(HABIT + "/check-in"), body.formatted(today.plusDays(1))).andExpect(status().isBadRequest());
        assertEquals(0, users.findByUsername(adaName).getXp());

        call(ada, post(HABIT + "/check-in"), body.formatted(today)).andExpect(status().isOk());
        // Sent again because the first answer got lost: refused, and counted once.
        call(ada, post(HABIT + "/check-in"), body.formatted(today)).andExpect(status().isConflict());
        assertEquals(10, users.findByUsername(adaName).getXp());
    }

    // ---- the introduction

    @Test
    void theIntroductionIsRememberedPerAccount() throws Exception {
        String profile = "/api/v1/user/profile";
        call(ada, get(profile), null).andExpect(jsonPath("$.data.welcomeSeen").value(false))
                .andExpect(jsonPath("$.data.tourSeen").value(false));

        call(ada, put("/api/v1/user/guide"), "{\"done\":\"WELCOME\"}").andExpect(status().isOk());
        call(ada, get(profile), null).andExpect(jsonPath("$.data.welcomeSeen").value(true))
                .andExpect(jsonPath("$.data.tourSeen").value(false));
        call(ada, put("/api/v1/user/guide"), "{\"done\":\"TOUR\"}").andExpect(status().isOk());
        call(ada, put("/api/v1/user/guide"), "{\"done\":\"TOUR\"}").andExpect(status().isOk());
        call(ada, get(profile), null).andExpect(jsonPath("$.data.tourSeen").value(true));

        call(ben, get(profile), null).andExpect(jsonPath("$.data.welcomeSeen").value(false))
                .andExpect(jsonPath("$.data.tourSeen").value(false));
        mvc.perform(put("/api/v1/user/guide").contentType(MediaType.APPLICATION_JSON).content("{\"done\":\"TOUR\"}"))
                .andExpect(status().isUnauthorized());
        call(ada, put("/api/v1/user/guide"), "{}").andExpect(status().isBadRequest());
        call(ada, put("/api/v1/user/guide"), "{\"done\":\"NOPE\"}").andExpect(status().isBadRequest());
    }

    // ---- undoing a check-in

    private org.springframework.test.web.servlet.ResultActions undo(String token, String id) throws Exception {
        return call(token, delete(HABIT + "/" + id + "/check-in"), null);
    }

    @Test
    void undoingACheckInTakesEverythingBackAndItCanBeDoneAgain() throws Exception {
        String id = create(ada, "Read", "");
        undo(ada, id).andExpect(status().isConflict()); // nothing to undo yet
        checkIn(ada, id).andExpect(status().isOk());

        undo(ben, id).andExpect(status().isNotFound());
        mvc.perform(delete(HABIT + "/" + id + "/check-in")).andExpect(status().isUnauthorized());
        assertEquals(10, users.findByUsername(adaName).getXp());

        undo(ada, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.completedToday").value(false))
                .andExpect(jsonPath("$.data.todayStatus").isEmpty())
                .andExpect(jsonPath("$.data.streak").value(0))
                .andExpect(jsonPath("$.data.longestStreak").value(0))
                .andExpect(jsonPath("$.data.last7Days.planned").value(0));
        undo(ada, id).andExpect(status().isConflict());
        // read back separately: it is gone from the database, not only from the answer
        call(ada, get(HABIT + "/" + id + "/progress"), null).andExpect(jsonPath("$.data.allTime.completed").value(0));
        call(ada, get(HABIT + "/stats"), null).andExpect(jsonPath("$.data.checkedInToday").value(0))
                .andExpect(jsonPath("$.data.last7Days.completed").value(0));
        call(ada, get(HABIT + "/weekly-review").param("week",
                LocalDate.now().with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()), null)
                .andExpect(jsonPath("$.data.total.completed").value(0));
        call(ada, get("/api/v1/user/profile"), null).andExpect(jsonPath("$.data.xp").value(0));

        checkIn(ada, id).andExpect(status().isOk()).andExpect(jsonPath("$.data.streak").value(1));
        assertEquals(10, users.findByUsername(adaName).getXp());
    }

    @Test
    void undoingGoesBackToWhatTheCheckInReplaced() throws Exception {
        String id = create(ada, "Read", ",\"minimumAction\":\"read one page\"");
        call(ada, post(HABIT + "/check-in"), "{\"habitId\":\"" + id + "\",\"minimum\":true}").andExpect(status().isOk());
        checkIn(ada, id).andExpect(status().isOk());
        undo(ada, id).andExpect(jsonPath("$.data.todayStatus").value("MINIMUM"));
        assertEquals(5, users.findByUsername(adaName).getXp());
        undo(ada, id).andExpect(jsonPath("$.data.todayStatus").isEmpty());
        assertEquals(0, users.findByUsername(adaName).getXp());

        call(ada, post(HABIT + "/" + id + "/skip"), "{\"date\":\"" + LocalDate.now() + "\",\"reason\":\"NO_TIME\"}").andExpect(status().isOk());
        undo(ada, id).andExpect(status().isConflict()); // a skip isn't a check-in
        checkIn(ada, id).andExpect(status().isOk());
        undo(ada, id).andExpect(jsonPath("$.data.todayStatus").value("SKIPPED"));
    }

    @Test
    void undoingTwiceAtOnceTakesTheXpBackOnce() throws Exception {
        String other = create(ada, "Walk", "");
        String id = create(ada, "Read", "");
        checkIn(ada, other).andExpect(status().isOk());
        checkIn(ada, id).andExpect(status().isOk());
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            List<Integer> results = new ArrayList<>();
            for (Future<Integer> f : pool.invokeAll(Collections.<Callable<Integer>>nCopies(4,
                    () -> undo(ada, id).andReturn().getResponse().getStatus()))) results.add(f.get());
            assertEquals(1, Collections.frequency(results, 200), results.toString());
            assertEquals(3, Collections.frequency(results, 409), results.toString());
        }
        assertEquals(10, users.findByUsername(adaName).getXp());
    }

    @Test
    void undoingRestoresTheStreakTheBestRunAndTheStage() {
        Habit drafted = new Habit();
        drafted.setTitle("Read");
        for (int phase = 1; phase <= 2; phase++) {
            Milestone stage = new Milestone();
            stage.setHabit(drafted);
            stage.setPhase(phase);
            stage.setTitle("Stage " + phase);
            stage.setStartDay(phase * 2 - 1);
            stage.setEndDay(phase * 2);
            drafted.getMilestones().add(stage);
        }
        UUID id = habits.saveGeneratedHabit(adaName, drafted, null, MON).getHabitId();
        habits.checkInToHabit(adaName, checkInRequest(id), MON);
        HabitDTO done = habits.checkInToHabit(adaName, checkInRequest(id), MON.plusDays(1)).getData();
        assertEquals("Stage 2", done.getMilestoneTitle());
        assertEquals(2, done.getLongestStreak());

        HabitDTO undone = habits.undoCheckIn(adaName, id, MON.plusDays(1)).getData();
        assertEquals("Stage 1", undone.getMilestoneTitle());
        assertEquals(1, undone.getStreak());
        assertEquals(1, undone.getLongestStreak());
        assertEquals("Stage 2", habits.checkInToHabit(adaName, checkInRequest(id), MON.plusDays(1)).getData().getMilestoneTitle());
        // Yesterday's session is no longer an accident of a moment ago.
        assertThrows(ApiException.class, () -> habits.undoCheckIn(adaName, id, MON.plusDays(2)));
    }

    @Test
    void undoingWithdrawsWhatWasAnnouncedBecauseOfIt() throws Exception {
        String adasHabit = create(ada, "Study", "");
        String bensHabit = create(ben, "Run", "");
        JsonNode squad = data(call(ada, post(GROUP + "/join"), join(adasHabit, "INVITE", null))).get(0);
        String path = GROUP + "/" + squad.get("id").asString();
        call(ben, post(GROUP + "/join"), join(bensHabit, "CODE", squad.get("inviteCode").asString())).andExpect(status().isOk());
        call(ada, put(path + "/goal"), "{\"target\":1}").andExpect(status().isOk());
        call(ada, put("/api/v1/notifications/preferences"), preferences(true)).andExpect(status().isOk());
        checkIn(ada, adasHabit).andExpect(status().isOk());
        String activity = data(call(ben, get(GROUP + "/mine"), null)).get(0).get("activity").get(0).get("id").asString();
        call(ben, put(path + "/cheer"), "{\"activityId\":\"" + activity + "\",\"cheer\":\"PROUD\"}").andExpect(status().isOk());
        call(ada, get("/api/v1/notifications"), null).andExpect(jsonPath("$.data.items", hasSize(2)));

        undo(ada, adasHabit).andExpect(status().isOk());
        call(ada, get("/api/v1/notifications"), null).andExpect(jsonPath("$.data.items", empty()));
        call(ben, get(GROUP + "/mine"), null).andExpect(jsonPath("$.data[0].activity", empty()))
                .andExpect(jsonPath("$.data[0].weeklyDone").value(0));

        // News that was already read stays, and isn't sent a second time.
        checkIn(ada, adasHabit).andExpect(status().isOk());
        call(ada, put("/api/v1/notifications/read"), null).andExpect(status().isOk());
        undo(ada, adasHabit).andExpect(status().isOk());
        checkIn(ada, adasHabit).andExpect(status().isOk());
        call(ada, get("/api/v1/notifications"), null).andExpect(jsonPath("$.data.items", hasSize(1)))
                .andExpect(jsonPath("$.data.unread").value(0));
    }

    @Test
    void daysOutsideTheHabitsLifeAreNamedInItsHistory() throws Exception {
        String id = create(ada, "Read", "");
        LocalDate monday = LocalDate.now().with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        call(ada, get(HABIT + "/" + id + "/progress"), null)
                .andExpect(jsonPath("$.data.days[0].date").value(monday.minusWeeks(4).toString()))
                .andExpect(jsonPath("$.data.days[0].state").value("NOT_STARTED"))
                .andExpect(jsonPath("$.data.days[27].state").value("NOT_STARTED"))
                .andExpect(jsonPath("$.data.habit.missedDate").isEmpty())
                .andExpect(jsonPath("$.data.last30Days.planned").value(0));
        call(ada, put(HABIT + "/" + id + "/archive"), null).andExpect(status().isOk());
        call(ada, get(HABIT + "/" + id + "/progress"), null)
                .andExpect(jsonPath("$.data.days[34].state").value("STOPPED"));
    }

    @Test
    void aTimeDecidesThePartOfTheDayAndRemindersNeedOne() throws Exception {
        call(ada, post(HABIT + "/create-habit"), plan("Read", ALL_DAYS, ",\"plannedAt\":\"19:30\",\"reminderMinutesBefore\":10,\"description\":\"Finish a book\""))
                .andExpect(jsonPath("$.data.plannedAt").value("19:30"))
                .andExpect(jsonPath("$.data.preferredTime").value("EVENING"))
                .andExpect(jsonPath("$.data.reminderMinutesBefore").value(10))
                .andExpect(jsonPath("$.data.description").value("Finish a book"));
        call(ada, post(HABIT + "/create-habit"), plan("Read", ALL_DAYS, ",\"reminderMinutesBefore\":10")).andExpect(status().isBadRequest());
    }

    @Test
    void pausingAndResuming() throws Exception {
        String id = create(ada, "Read", "");
        call(ada, put(HABIT + "/" + id + "/pause"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paused").value(true)).andExpect(jsonPath("$.data.plannedToday").value(false));
        call(ada, put(HABIT + "/" + id + "/pause"), null).andExpect(status().isConflict());
        checkIn(ada, id).andExpect(status().isBadRequest());
        call(ada, put(HABIT + "/" + id + "/resume"), null).andExpect(jsonPath("$.data.plannedToday").value(true));
        checkIn(ada, id).andExpect(status().isOk());
    }

    @Test
    void deletingErasesTheHabitItsHistoryAndReactionsButNotTheXp() throws Exception {
        String id = create(ada, "Read", "");
        String bens = create(ben, "Run", "");
        JsonNode squad = data(call(ada, post(GROUP + "/join"), join(id, "INVITE", null))).get(0);
        call(ben, post(GROUP + "/join"), join(bens, "CODE", squad.get("inviteCode").asString())).andExpect(status().isOk());
        checkIn(ada, id).andExpect(status().isOk());
        String activity = data(call(ben, get(GROUP + "/mine"), null)).get(0).get("activity").get(0).get("id").asString();
        call(ben, put(GROUP + "/" + squad.get("id").asString() + "/cheer"), "{\"activityId\":\"" + activity + "\",\"cheer\":\"PROUD\"}")
                .andExpect(status().isOk());

        call(ben, delete(HABIT + "/" + id), null).andExpect(status().isNotFound());
        call(ada, delete(HABIT + "/" + id), null).andExpect(status().isOk());
        call(ada, get(HABIT + "/get-habit/" + id), null).andExpect(status().isNotFound());
        call(ada, get(GROUP + "/mine"), null).andExpect(jsonPath("$.data", empty()));
        call(ada, get("/api/v1/user/profile"), null).andExpect(jsonPath("$.data.xp").value(10));
    }

    @Test
    void aSkippedDayCanStillBeDoneLater() throws Exception {
        String id = create(ada, "Read", "");
        String today = LocalDate.now().toString();
        call(ada, post(HABIT + "/" + id + "/skip"), "{\"date\":\"" + today + "\",\"reason\":\"NO_TIME\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.todayStatus").value("SKIPPED"));
        call(ada, post(HABIT + "/" + id + "/skip"), "{\"date\":\"" + today + "\"}").andExpect(status().isConflict());
        checkIn(ada, id).andExpect(status().isOk()).andExpect(jsonPath("$.data.last7Days.skipped").value(0));
    }

    @Test
    void rejectsMalformedRequests() throws Exception {
        String id = create(ada, "Read", "");
        call(ada, post(HABIT + "/check-in"), "{}").andExpect(status().isBadRequest());
        call(ada, post(HABIT + "/check-in"), "{\"habitId\":\"nope\"}").andExpect(status().isBadRequest());
        call(ada, post(HABIT + "/" + id + "/skip"), "{\"date\":\"" + LocalDate.now().plusDays(1) + "\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void todayFollowsTheUsersTimeZone() throws Exception {
        String id = create(ada, "Read", "");
        // These two zones are 26 hours apart, so they never share a date.
        LocalDate ahead = LocalDate.now(java.time.ZoneId.of("Pacific/Kiritimati"));
        mvc.perform(post(HABIT + "/check-in").header("Authorization", "Bearer " + ada)
                        .header(ClientDate.TIMEZONE_HEADER, "Pacific/Kiritimati")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"habitId\":\"" + id + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lastSevenDays[6].date").value(ahead.toString()));
        mvc.perform(get(HABIT + "/get-habit/" + id).header("Authorization", "Bearer " + ada)
                        .header(ClientDate.TIMEZONE_HEADER, "Etc/GMT+12"))
                .andExpect(jsonPath("$.data.completedToday").value(false));
    }

    // ---- missed days (dates are passed to the service directly, so days can go by)

    @Test
    void aMissedDayCanBeMovedToAFreeDayAndDoneThere() {
        UUID id = habits.createHabit(adaName, mondayWednesday(), MON).getData().getHabitId();
        LocalDate tuesday = MON.plusDays(1);

        HabitDTO before = habits.getHabit(adaName, id, tuesday).getData();
        assertEquals(MON, before.getMissedDate());
        assertTrue(before.getRescheduleOptions().contains(tuesday));

        HabitDTO moved = habits.reschedule(adaName, id, move(MON, tuesday), tuesday).getData();
        assertNull(moved.getMissedDate());
        assertTrue(moved.isPlannedToday());
        assertEquals(0, moved.getLast7Days().getPlanned());

        HabitDTO done = habits.checkInToHabit(adaName, checkInRequest(id), tuesday).getData();
        assertEquals(1, done.getLast7Days().getPlanned());
        assertEquals(1, done.getLast7Days().getCompleted());
    }

    @Test
    void sessionsOnlyMoveToFreeDaysWithinAWeek() {
        UUID id = habits.createHabit(adaName, mondayWednesday(), MON).getData().getHabitId();
        LocalDate tuesday = MON.plusDays(1);
        for (LocalDate to : List.of(MON.plusDays(2), MON, tuesday.plusDays(7))) {
            ApiException e = assertThrows(ApiException.class, () -> habits.reschedule(adaName, id, move(MON, to), tuesday));
            assertEquals(HttpStatus.BAD_REQUEST, e.getStatus());
        }
    }

    @Test
    void sayingWhyADayWasMissedDoesNotTouchTheSchedule() {
        UUID id = habits.createHabit(adaName, mondayWednesday(), MON).getData().getHabitId();
        SkipRequest skip = new SkipRequest();
        skip.setDate(MON);
        skip.setReason(MissReason.FORGOT);
        HabitDTO after = habits.skip(adaName, id, skip, MON.plusDays(1)).getData();
        assertNull(after.getMissedDate());
        assertEquals(List.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), after.getScheduledDays());
        assertEquals(MON.plusDays(2), after.getNextDate());
    }

    @Test
    void checkingInOnARestDayIsRejected() {
        UUID id = habits.createHabit(adaName, mondayWednesday(), MON).getData().getHabitId();
        assertThrows(ApiException.class, () -> habits.checkInToHabit(adaName, checkInRequest(id), MON.plusDays(1)));
    }

    @Test
    void stagesAdvanceWithCompletedSessionsNotElapsedDays() {
        Habit drafted = new Habit();
        drafted.setTitle("Read");
        for (int phase = 1; phase <= 2; phase++) {
            Milestone stage = new Milestone();
            stage.setHabit(drafted);
            stage.setPhase(phase);
            stage.setTitle("Stage " + phase);
            stage.setStartDay(phase * 2 - 1);
            stage.setEndDay(phase * 2);
            drafted.getMilestones().add(stage);
        }
        UUID id = habits.saveGeneratedHabit(adaName, drafted, null, MON).getHabitId();
        habits.checkInToHabit(adaName, checkInRequest(id), MON);
        assertEquals("Stage 1", habits.getHabit(adaName, id, MON.plusDays(30)).getData().getMilestoneTitle());
        assertEquals("Stage 2", habits.checkInToHabit(adaName, checkInRequest(id), MON.plusDays(30)).getData().getMilestoneTitle());
    }

    // ---- drafted stages

    @Test
    void draftedStagesKeepTheUsersOwnPlanAndStayPrivate() throws Exception {
        call(ada, post(HABIT + "/generate-habits"),
                "{\"rawGoalDescription\":\"Read\",\"plan\":" + plan("Read novels", "[\"MONDAY\"]", ",\"targetMinutes\":30") + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Read novels"))
                .andExpect(jsonPath("$.data.scheduledDays", contains("MONDAY")))
                .andExpect(jsonPath("$.data.milestones", hasSize(4)))
                .andExpect(jsonPath("$.data.milestoneTarget").value("10 minutes"))
                .andExpect(jsonPath("$.data.groupId").isEmpty());
    }

    // ---- ownership and accounts

    @Test
    void otherPeoplesHabitsLookLikeTheyDoNotExist() throws Exception {
        String id = create(ada, "Read", "");
        String date = "{\"date\":\"" + LocalDate.now() + "\",\"to\":\"" + LocalDate.now().plusDays(1) + "\"}";
        call(ben, get(HABIT + "/get-habit/" + id), null).andExpect(status().isNotFound());
        call(ben, get(HABIT + "/" + id + "/progress"), null).andExpect(status().isNotFound());
        call(ben, put(HABIT + "/update-habit/" + id), plan("Mine now", ALL_DAYS, "")).andExpect(status().isNotFound());
        call(ben, put(HABIT + "/" + id + "/archive"), null).andExpect(status().isNotFound());
        checkIn(ben, id).andExpect(status().isNotFound());
        call(ben, post(HABIT + "/" + id + "/skip"), date).andExpect(status().isNotFound());
        call(ben, post(HABIT + "/" + id + "/reschedule"), date).andExpect(status().isNotFound());
        call(ben, post(GROUP + "/join"), join(id, "MATCH", null)).andExpect(status().isNotFound());
    }

    @Test
    void anyoneCanPing() throws Exception {
        mvc.perform(get("/ping")).andExpect(status().isOk()).andExpect(content().string("pong"));
        mvc.perform(head("/ping")).andExpect(status().isOk());
    }

    @Test
    void everythingNeedsAToken() throws Exception {
        mvc.perform(get(HABIT + "/my-active-habit")).andExpect(status().isUnauthorized());
        mvc.perform(get(GROUP + "/mine")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get(HABIT + "/weekly-review")).andExpect(status().isUnauthorized());
        mvc.perform(post(HABIT + "/check-in").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }

    @Test
    void signingUpWithATakenUsernameGivesNoToken() throws Exception {
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content(signUpBody(adaName, "Eve")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    void onlyAdultsCanSignUp() throws Exception {
        LocalDate today = LocalDate.now();
        Map<String, String> refused = new LinkedHashMap<>();
        refused.put(today.plusDays(1).toString(), "future");
        refused.put(today.toString(), "at least 18");
        refused.put(today.minusYears(18).plusDays(1).toString(), "at least 18");
        refused.put("2001-02-29", "doesn't exist");
        refused.put("soon", "doesn't exist");
        refused.put("", "Enter your date of birth");
        for (Map.Entry<String, String> date : refused.entrySet()) {
            String name = "kid" + UUID.randomUUID();
            mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                            .content(signUpBody(name, "Kid").replace("2000-01-01", date.getKey())))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message", containsString(date.getValue())))
                    .andExpect(jsonPath("$.accessToken").doesNotExist());
            assertNull(users.findByUsername(name));
        }
        String grownUp = "grown" + UUID.randomUUID();
        mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(signUpBody(grownUp, "Gwen").replace("2000-01-01", today.minusYears(18).toString())))
                .andExpect(status().isOk());
        assertEquals(18, users.findByUsername(grownUp).getAge());
    }

    @Test
    void loginRefreshAndLogout() throws Exception {
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + adaName + "\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody-here\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
        Cookie refresh = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + adaName + "\",\"password\":\"pw\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("refreshToken");
        assertNotNull(refresh);
        mvc.perform(get("/auth/refresh").cookie(refresh)).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
        mvc.perform(get("/auth/refresh")).andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/logout")).andExpect(status().isOk());
    }

    @Test
    void theAccountEndpointNeverReturnsThePasswordHash() throws Exception {
        call(ada, get("/api/v1/user/me"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value(adaName))
                .andExpect(content().string(not(containsString("password"))));
    }

    // ---- squads

    @Test
    void matchingPutsPeopleTogetherOnlyWhenAsked() throws Exception {
        String adasHabit = create(ada, "Save money", ",\"category\":\"FINANCE\"");
        String bensHabit = create(ben, "Budget", ",\"category\":\"FINANCE\"");
        String squadId = data(call(ada, post(GROUP + "/join"), join(adasHabit, "MATCH", null)).andExpect(status().isOk()))
                .get(0).get("id").asString();
        call(ada, post(GROUP + "/join"), join(adasHabit, "MATCH", null)).andExpect(status().isConflict());
        call(ben, get(GROUP + "/" + squadId), null).andExpect(status().isNotFound());

        call(ben, post(GROUP + "/join"), join(bensHabit, "MATCH", null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(squadId))
                .andExpect(jsonPath("$.data[0].members", hasSize(greaterThanOrEqualTo(2))));
        call(ben, get(GROUP + "/" + squadId), null).andExpect(status().isOk());

        // leaving ends the sharing but not the habit
        call(ben, delete(GROUP + "/" + squadId + "/membership"), null).andExpect(jsonPath("$.data", empty()));
        call(ben, get(HABIT + "/get-habit/" + bensHabit), null).andExpect(jsonPath("$.data.groupId").isEmpty());
        call(ada, get(GROUP + "/mine"), null).andExpect(jsonPath("$.data[0].members", hasSize(1)));
    }

    @Test
    void whoeverWasFirstHearsWhenSomeoneJoins() throws Exception {
        String adasHabit = create(ada, "Paint", ",\"category\":\"CREATIVITY\"");
        String bensHabit = create(ben, "Secret sketch", ",\"category\":\"CREATIVITY\"");
        call(ada, put("/api/v1/notifications/preferences"), preferences(true)).andExpect(status().isOk());
        JsonNode squad = data(call(ada, post(GROUP + "/join"), join(adasHabit, "MATCH", null))).get(0);
        call(ada, get("/api/v1/notifications"), null).andExpect(jsonPath("$.data.items", empty())); // not about yourself

        call(ben, post(GROUP + "/join"), join(bensHabit, "MATCH", null)).andExpect(jsonPath("$.data[0].id").value(squad.get("id").asString()));
        call(ada, get("/api/v1/notifications"), null).andExpect(jsonPath("$.data.items", hasSize(1)))
                .andExpect(jsonPath("$.data.items[0].title", containsString("joined your squad")))
                .andExpect(content().string(not(containsString("Secret sketch"))));
        call(ben, get("/api/v1/notifications"), null).andExpect(jsonPath("$.data.items", empty()));

        // leaving and coming back is not news again
        call(ben, delete(GROUP + "/" + squad.get("id").asString() + "/membership"), null);
        call(ben, post(GROUP + "/join"), join(bensHabit, "MATCH", null)).andExpect(status().isOk());
        call(ada, get("/api/v1/notifications"), null).andExpect(jsonPath("$.data.items", hasSize(1)));
    }

    @Test
    void squadsSeeOnlyWhatMembersShare() throws Exception {
        String adasHabit = create(ada, "Meditate", "");
        create(ada, "Something private", "");
        String bensHabit = create(ben, "Breathe", "");
        JsonNode squad = data(call(ada, post(GROUP + "/join"), join(adasHabit, "INVITE", null))).get(0);
        assertTrue(squad.get("inviteOnly").asBoolean());
        String code = squad.get("inviteCode").asString();
        checkIn(ada, adasHabit).andExpect(status().isOk());

        call(ben, post(GROUP + "/join"), join(bensHabit, "CODE", "WRONG")).andExpect(status().isNotFound());
        call(ben, post(GROUP + "/join"), join(bensHabit, "CODE", code.toLowerCase())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].members[1].checkedInToday").value(true))
                .andExpect(jsonPath("$.data[0].members[1].habitTitle").value("Meditate"))
                .andExpect(jsonPath("$.data[0].activity", hasSize(1)))
                .andExpect(content().string(not(containsString("Something private"))));

        call(ada, put(GROUP + "/" + squad.get("id").asString() + "/sharing"), "{\"shareTitle\":false,\"shareProgress\":false}")
                .andExpect(jsonPath("$.data[0].sharing.shareProgress").value(false));
        call(ben, get(GROUP + "/mine"), null)
                .andExpect(jsonPath("$.data[0].members[1].sharing").value(false))
                .andExpect(content().string(not(containsString("Meditate"))))
                .andExpect(jsonPath("$.data[0].members[1].checkedInToday").isEmpty())
                .andExpect(jsonPath("$.data[0].members[1].streak").isEmpty())
                .andExpect(jsonPath("$.data[0].activity", empty()));
    }

    @Test
    void joiningSharesNothingUnlessTheMemberSaysSo() throws Exception {
        String adasHabit = create(ada, "Therapy homework", "");
        String bensHabit = create(ben, "Run", "");
        String body = "{\"habitId\":\"" + adasHabit + "\",\"mode\":\"INVITE\",\"name\":\"Sunday crew\"}";
        JsonNode squad = data(call(ada, post(GROUP + "/join"), body)).get(0);
        assertEquals("Sunday crew", squad.get("name").asString());
        checkIn(ada, adasHabit).andExpect(status().isOk());
        String seen = call(ben, post(GROUP + "/join"), join(bensHabit, "CODE", squad.get("inviteCode").asString()))
                .andExpect(jsonPath("$.data[0].members[1].checkedInToday").isEmpty())
                .andExpect(jsonPath("$.data[0].activity", empty()))
                .andReturn().getResponse().getContentAsString();
        assertFalse(seen.contains("Therapy"));
        call(ben, get(GROUP + "/" + squad.get("id").asString()), null).andExpect(content().string(not(containsString("Therapy"))));
    }

    @Test
    void onlyTheOwnerRunsAnInviteOnlySquad() throws Exception {
        String adasHabit = create(ada, "Study", "");
        String bensHabit = create(ben, "Study too", "");
        JsonNode squad = data(call(ada, post(GROUP + "/join"), join(adasHabit, "INVITE", null))).get(0);
        String path = GROUP + "/" + squad.get("id").asString();
        String code = squad.get("inviteCode").asString();
        call(ben, put(path + "/goal"), "{\"target\":2}").andExpect(status().isNotFound());
        JsonNode bens = data(call(ben, post(GROUP + "/join"), join(bensHabit, "CODE", code))).get(0);
        assertFalse(bens.get("owner").asBoolean());
        String adaMember = bens.get("members").get(1).get("id").asString();

        call(ben, put(path + "/goal"), "{\"target\":2}").andExpect(status().isForbidden());
        call(ben, post(path + "/invite-code"), null).andExpect(status().isForbidden());
        call(ben, delete(path + "/members/" + adaMember), null).andExpect(status().isForbidden());

        call(ada, put(path + "/goal"), "{\"intention\":\"Exam week\",\"target\":2}").andExpect(jsonPath("$.data[0].weeklyTarget").value(2));
        call(ada, put(path + "/goal"), "{\"target\":0}").andExpect(status().isBadRequest());
        call(ada, put("/api/v1/notifications/preferences"), preferences(true)).andExpect(status().isOk());
        checkIn(ada, adasHabit);
        call(ada, get("/api/v1/notifications"), null).andExpect(jsonPath("$.data.items", empty()));
        checkIn(ben, bensHabit);
        call(ben, get(GROUP + "/mine"), null).andExpect(jsonPath("$.data[0].weeklyDone").value(2))
                .andExpect(jsonPath("$.data[0].weeklyIntention").value("Exam week"));
        call(ada, get("/api/v1/notifications"), null).andExpect(jsonPath("$.data.items", hasSize(1)))
                .andExpect(jsonPath("$.data.items[0].title", containsString("reached its weekly goal")));
        call(ben, get("/api/v1/notifications"), null).andExpect(jsonPath("$.data.items", empty())); // squad news is off by default

        String benMember = data(call(ada, get(GROUP + "/mine"), null)).get(0).get("members").get(1).get("id").asString();
        String newCode = data(call(ada, delete(path + "/members/" + benMember), null).andExpect(jsonPath("$.data[0].members", hasSize(1))))
                .get(0).get("inviteCode").asString();
        assertNotEquals(code, newCode);
        call(ben, get(GROUP + "/mine"), null).andExpect(jsonPath("$.data", empty()));
        call(ben, post(GROUP + "/join"), join(bensHabit, "CODE", code)).andExpect(status().isNotFound());
    }

    @Test
    void encouragementIsForSharedSessionsOnly() throws Exception {
        String adasHabit = create(ada, "Study", "");
        String bensHabit = create(ben, "Run", "");
        JsonNode squad = data(call(ada, post(GROUP + "/join"), join(adasHabit, "INVITE", null))).get(0);
        String path = GROUP + "/" + squad.get("id").asString();
        call(ben, post(GROUP + "/join"), join(bensHabit, "CODE", squad.get("inviteCode").asString()));
        call(ada, put("/api/v1/notifications/preferences"), preferences(true)).andExpect(status().isOk());
        checkIn(ada, adasHabit);
        String activity = data(call(ben, get(GROUP + "/mine"), null)).get(0).get("activity").get(0).get("id").asString();
        String cheer = "{\"activityId\":\"" + activity + "\",\"cheer\":\"%s\"}";

        call(ada, put(path + "/cheer"), cheer.formatted("PROUD")).andExpect(status().isNotFound()); // not your own
        call(ben, put(path + "/cheer"), cheer.formatted("RUDE")).andExpect(status().isBadRequest());
        call(ben, put(path + "/cheer"), cheer.formatted("PROUD")).andExpect(status().isOk());
        call(ben, put(path + "/cheer"), cheer.formatted("LETS_GO")).andExpect(jsonPath("$.data[0].activity[0].cheers", hasSize(1)))
                .andExpect(jsonPath("$.data[0].activity[0].cheers[0].cheer").value("LETS_GO"));
        call(ada, get("/api/v1/notifications"), null).andExpect(jsonPath("$.data.unread").value(1)); // changing it isn't news
        call(ada, put("/api/v1/notifications/read"), null).andExpect(status().isOk());
        call(ada, get("/api/v1/notifications"), null).andExpect(jsonPath("$.data.unread").value(0));

        call(ada, put(path + "/sharing"), "{\"shareProgress\":false}");
        call(ben, put(path + "/cheer"), cheer.formatted("PROUD")).andExpect(status().isNotFound());
    }

    @Test
    void blockedPeopleDoNotSeeEachOtherAndAreNotMatchedAgain() throws Exception {
        String adasHabit = create(ada, "Cook", ",\"category\":\"NUTRITION\"");
        String bensHabit = create(ben, "Bake", ",\"category\":\"NUTRITION\"");
        JsonNode squad = data(call(ada, post(GROUP + "/join"), join(adasHabit, "MATCH", null))).get(0);
        JsonNode bens = data(call(ben, post(GROUP + "/join"), join(bensHabit, "MATCH", null))).get(0);
        assertEquals(squad.get("id"), bens.get("id"));
        String path = GROUP + "/" + squad.get("id").asString();
        call(ada, put(path + "/goal"), "{\"intention\":\"free text\",\"target\":5}").andExpect(status().isBadRequest());
        call(ada, put(path + "/goal"), "{\"target\":5}").andExpect(status().isOk());

        String adaMember = bens.get("members").get(1).get("id").asString();
        call(ben, post(path + "/members/" + adaMember + "/report"), "{\"reason\":\"SPAM\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].members", hasSize(1)));
        call(ada, get(GROUP + "/mine"), null).andExpect(jsonPath("$.data[0].members", hasSize(1)));
        call(ben, delete(path + "/membership"), null);
        call(ben, post(GROUP + "/join"), join(bensHabit, "MATCH", null)).andExpect(jsonPath("$.data[0].id", not(squad.get("id").asString())));
    }

    @Test
    void clientsCanOnlyRecordTheEventsThatAreTheirs() throws Exception {
        call(ada, post("/api/v1/user/events"), "{\"type\":\"RECOVERY_STARTED\"}").andExpect(status().isOk());
        call(ada, post("/api/v1/user/events"), "{\"type\":\"HABIT_CHECKED_IN\"}").andExpect(status().isBadRequest());
        call(ada, post("/api/v1/user/events"), "{\"type\":\"ONBOARDING_STARTED\"}").andExpect(status().isOk());
        call(ada, post("/api/v1/user/events"), "{\"type\":\"LIVE_EVENT_COMPLETED\"}").andExpect(status().isBadRequest());
    }

    // ---- levels, achievements and the weekly challenge

    @Test
    void aCheckInSaysWhatItBroughtAndUndoingTakesItBack() throws Exception {
        String id = create(ada, "Read", "");
        String achievements = "/api/v1/user/achievements";
        call(ada, get(achievements), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("FIRST_STEP"))
                .andExpect(jsonPath("$.data[*].earnedOn", everyItem(nullValue())));

        // XP and achievements sent by the client are ignored.
        call(ada, post(HABIT + "/check-in"), "{\"habitId\":\"" + id + "\",\"xp\":5000,\"reward\":{\"xp\":5000}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reward.xp").value(10))
                .andExpect(jsonPath("$.data.reward.newLevel").isEmpty())
                .andExpect(jsonPath("$.data.reward.achievements", hasSize(1)))
                .andExpect(jsonPath("$.data.reward.achievements[0].id").value("FIRST_STEP"));
        call(ada, get(achievements), null).andExpect(jsonPath("$.data[0].earnedOn").isNotEmpty())
                .andExpect(jsonPath("$.data[1].earnedOn").isEmpty())
                .andExpect(jsonPath("$.data[1].done").value(1)).andExpect(jsonPath("$.data[1].goal").value(3));
        call(ben, get(achievements), null).andExpect(jsonPath("$.data[0].earnedOn").isEmpty());
        call(ada, get(HABIT + "/my-active-habit"), null).andExpect(jsonPath("$.data[0].reward").isEmpty());
        mvc.perform(get(achievements)).andExpect(status().isUnauthorized());

        undo(ada, id).andExpect(status().isOk());
        call(ada, get(achievements), null).andExpect(jsonPath("$.data[0].earnedOn").isEmpty());
    }

    @Test
    void undoingOneOfTwoCheckInsKeepsWhatTheOtherStillEarns() throws Exception {
        String read = create(ada, "Read", "");
        String walk = create(ada, "Walk", "");
        checkIn(ada, read).andExpect(jsonPath("$.data.reward.achievements", hasSize(1)));
        checkIn(ada, walk).andExpect(jsonPath("$.data.reward.achievements", empty()));
        undo(ada, read).andExpect(status().isOk());
        call(ada, get("/api/v1/user/achievements"), null).andExpect(jsonPath("$.data[0].earnedOn").isNotEmpty());
        undo(ada, walk).andExpect(status().isOk());
        call(ada, get("/api/v1/user/achievements"), null).andExpect(jsonPath("$.data[0].earnedOn").isEmpty());
    }

    @Test
    void simultaneousCheckInsOnDifferentHabitsEarnAnAchievementOnce() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 4; i++) ids.add(create(ada, "Habit " + i, ""));
        int announced = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            List<Callable<JsonNode>> taps = ids.stream().map(id -> (Callable<JsonNode>) () -> data(checkIn(ada, id))).toList();
            for (Future<JsonNode> f : pool.invokeAll(taps)) announced += f.get().get("reward").get("achievements").size();
        }
        assertEquals(1, announced);
        assertEquals(1, badges.findAllByUserUsername(adaName).size());
        assertEquals(40, users.findByUsername(adaName).getXp());
    }

    @Test
    void reachingALevelIsSaidOnceAndAchievementsOutliveTheHabit() {
        UUID id = habits.createHabit(adaName, everyDay("Read"), MON).getData().getHabitId();
        RewardDTO reward = null;
        for (int day = 0; day < 10; day++) {
            if (reward != null) assertNull(reward.getNewLevel());
            reward = habits.checkInToHabit(adaName, checkInRequest(id), MON.plusDays(day)).getData().getReward();
        }
        assertEquals(2, reward.getNewLevel());
        assertEquals("Finding your feet", reward.getNewLevelName());
        assertEquals(List.of("SHOWING_UP"), reward.getAchievements().stream().map(AchievementDTO::getId).toList());

        LocalDate tenth = MON.plusDays(9);
        habits.undoCheckIn(adaName, id, tenth);
        assertEquals(90, users.findByUsername(adaName).getXp());
        assertFalse(earned().contains(Achievement.SHOWING_UP));
        assertTrue(earned().contains(Achievement.FULL_WEEK)); // from the week before
        assertEquals(2, habits.checkInToHabit(adaName, checkInRequest(id), tenth).getData().getReward().getNewLevel());

        Set<Achievement> before = earned();
        habits.deleteHabit(adaName, id, LocalDate.now());
        assertEquals(before, earned());
        // A new first session isn't a first step any more, and undoing it doesn't take the old one away.
        UUID next = habits.createHabit(adaName, everyDay("Walk"), tenth.plusDays(1)).getData().getHabitId();
        assertTrue(habits.checkInToHabit(adaName, checkInRequest(next), tenth.plusDays(1)).getData().getReward().getAchievements().isEmpty());
        habits.undoCheckIn(adaName, next, tenth.plusDays(1));
        assertEquals(before, earned());
    }

    @Test
    void aFinishedChallengeStaysFinishedUnlessItsLastSessionIsUndone() {
        UUID id = habits.createHabit(adaName, everyDay("Read"), MON).getData().getHabitId();
        assertEquals(5, challenge(MON).getTarget());
        for (int day = 0; day < 4; day++) {
            assertFalse(habits.checkInToHabit(adaName, checkInRequest(id), MON.plusDays(day)).getData().getReward().isChallengeCompleted());
        }
        LocalDate friday = MON.plusDays(4);
        assertTrue(habits.checkInToHabit(adaName, checkInRequest(id), friday).getData().getReward().isChallengeCompleted());
        assertTrue(challenge(friday).isCompleted());

        habits.undoCheckIn(adaName, id, friday);
        assertFalse(challenge(friday).isCompleted());
        assertEquals(4, challenge(friday).getDone());
        assertTrue(habits.checkInToHabit(adaName, checkInRequest(id), friday).getData().getReward().isChallengeCompleted());

        // More sessions, a break or a new habit don't ask again or move the target.
        LocalDate saturday = friday.plusDays(1);
        assertFalse(habits.checkInToHabit(adaName, checkInRequest(id), saturday).getData().getReward().isChallengeCompleted());
        habits.createHabit(adaName, everyDay("Walk"), saturday);
        habits.pause(adaName, id, saturday.plusDays(1));
        assertTrue(challenge(saturday.plusDays(1)).isCompleted());
        assertEquals(5, challenge(saturday.plusDays(1)).getTarget());

        // Monday starts a new one.
        habits.resume(adaName, id, MON.plusDays(7));
        assertFalse(challenge(MON.plusDays(7)).isCompleted());
        assertEquals(0, challenge(MON.plusDays(7)).getDone());
    }

    @Test
    void earlierProgressIsSavedOnceAndNotAnnouncedAsNews() {
        UUID id = habits.createHabit(adaName, everyDay("Read"), MON).getData().getHabitId();
        for (int day = 0; day < 3; day++) habits.checkInToHabit(adaName, checkInRequest(id), MON.plusDays(day));
        badges.deleteAll(badges.findAllByUserUsername(adaName)); // as if achievements didn't exist yet
        RewardDTO reward = habits.checkInToHabit(adaName, checkInRequest(id), MON.plusDays(3)).getData().getReward();
        assertTrue(reward.getAchievements().isEmpty());
        assertEquals(Set.of(Achievement.FIRST_STEP, Achievement.FINDING_YOUR_RHYTHM), earned());

        badges.deleteAll(badges.findAllByUserUsername(adaName));
        assertTrue(badges.findUsernamesWithProgressButNoBadge().contains(adaName));
        catchUp.run();
        catchUp.run();
        assertEquals(2, badges.findAllByUserUsername(adaName).size());
        assertEquals(MON, badges.findAllByUserUsername(adaName).stream()
                .filter(b -> b.getAchievement() == Achievement.FIRST_STEP).findFirst().orElseThrow().getEarnedOn());
    }

    private Set<Achievement> earned() {
        return badges.findAllByUserUsername(adaName).stream().map(UserBadge::getAchievement).collect(Collectors.toSet());
    }

    private ChallengeDTO challenge(LocalDate today) {
        return habits.getDashboardStats(adaName, today).getData().getChallenge();
    }

    private static HabitPlanRequest everyDay(String title) {
        HabitPlanRequest plan = new HabitPlanRequest();
        plan.setTitle(title);
        plan.setScheduledDays(EnumSet.allOf(DayOfWeek.class));
        return plan;
    }

    // ---- helpers

    private static String preferences(boolean squad) {
        return "{\"habitReminders\":true,\"squad\":" + squad + ",\"reviewDay\":\"SUNDAY\",\"reviewTime\":\"18:00\"}";
    }

    private String signUpBody(String username, String firstName) {
        return """
                {"username":"%s","password":"pw","email":"x@example.com","dateOfBirth":"2000-01-01",
                 "gender":"FEMALE","firstName":"%s","lastName":"Test"}
                """.formatted(username, firstName);
    }

    private String signUp(String username, String firstName) throws Exception {
        return json.readTree(mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(signUpBody(username, firstName)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("accessToken").asString();
    }

    private org.springframework.test.web.servlet.ResultActions call(String token, MockHttpServletRequestBuilder request, String body)
            throws Exception {
        request.header("Authorization", "Bearer " + token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(request);
    }

    private org.springframework.test.web.servlet.ResultActions checkIn(String token, String id) throws Exception {
        return call(token, post(HABIT + "/check-in"), "{\"habitId\":\"" + id + "\"}");
    }

    private JsonNode data(org.springframework.test.web.servlet.ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("data");
    }

    private String create(String token, String title, String extra) throws Exception {
        return data(call(token, post(HABIT + "/create-habit"), plan(title, ALL_DAYS, extra)).andExpect(status().isOk()))
                .get("habitId").asString();
    }

    private static String plan(String title, String days, String extra) {
        return "{\"title\":\"" + title + "\",\"scheduledDays\":" + days + extra + "}";
    }

    private static String join(String habitId, String mode, String code) {
        return "{\"habitId\":\"" + habitId + "\",\"mode\":\"" + mode + "\",\"sharing\":{\"shareTitle\":true,\"shareProgress\":true}" + (code == null ? "" : ",\"inviteCode\":\"" + code + "\"") + "}";
    }

    private static HabitPlanRequest mondayWednesday() {
        HabitPlanRequest plan = new HabitPlanRequest();
        plan.setTitle("Read");
        plan.setScheduledDays(EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY));
        return plan;
    }

    private static CheckInRequest checkInRequest(UUID id) {
        CheckInRequest request = new CheckInRequest();
        request.setHabitId(id);
        return request;
    }

    private static RescheduleRequest move(LocalDate from, LocalDate to) {
        RescheduleRequest request = new RescheduleRequest();
        request.setDate(from);
        request.setTo(to);
        return request;
    }

    @Test
    void withoutGoogleSetUpThereIsNoGoogleButton() throws Exception {
        mvc.perform(get("/auth/providers")).andExpect(status().isOk()).andExpect(jsonPath("$.data.google").value(false));
        mvc.perform(get("/oauth2/authorization/google")).andExpect(status().isUnauthorized());
    }
}
