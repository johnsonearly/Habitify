package com.johnson.habit.service.notification;

import com.johnson.habit.dto.UserDTO;
import com.johnson.habit.dto.habit.CheckInRequest;
import com.johnson.habit.dto.habit.HabitPlanRequest;
import com.johnson.habit.dto.notification.NotificationListDTO.Item;
import com.johnson.habit.dto.notification.NotificationPreferencesDTO;
import com.johnson.habit.dto.notification.PushSubscriptionRequest;
import com.johnson.habit.entity.enums.Gender;
import com.johnson.habit.entity.enums.NotificationType;
import com.johnson.habit.repository.NotificationPreferenceRepository;
import com.johnson.habit.repository.PushSubscriptionRepository;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.HabitService;
import com.johnson.habit.service.UserService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/** The scheduler's work with the clock in our hands. The push service is a stand-in on localhost. */
@SpringBootTest
class ReminderTests {
    private static final LocalDate MON = LocalDate.of(2026, 6, 1);
    private static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");
    // The browser keys from RFC 8291's example, and a throwaway VAPID pair (the example's other keys).
    private static final String BROWSER_KEY = "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4";
    private static final String BROWSER_AUTH = "BTBZMqHH6r4Tts7J_aSIgg";

    private static final Queue<Integer> answers = new ConcurrentLinkedQueue<>();
    private static final List<Map<String, List<String>>> received = new CopyOnWriteArrayList<>();
    private static String pushHost;

    @Autowired ReminderPlanner planner;
    @Autowired PushDispatcher dispatcher;
    @Autowired NotificationService notifications;
    @Autowired NotificationPreferenceRepository preferences;
    @Autowired PushSubscriptionRepository subscriptions;
    @Autowired UserRepository userRepository;
    @Autowired HabitService habits;
    @Autowired UserService users;

    private String user;

    @DynamicPropertySource
    static void fakePushService(DynamicPropertyRegistry registry) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            received.add(Map.copyOf(exchange.getRequestHeaders()));
            exchange.sendResponseHeaders(Optional.ofNullable(answers.poll()).orElse(201), -1);
            exchange.close();
        });
        server.start();
        pushHost = "http://localhost:" + server.getAddress().getPort();
        registry.add("push.vapid.public-key", () -> "BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8");
        registry.add("push.vapid.private-key", () -> "yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw");
        registry.add("push.vapid.subject", () -> "mailto:test@example.com");
        registry.add("push.allowed-hosts", () -> "localhost,fcm.googleapis.com");
    }

    @BeforeEach
    void someone() {
        user = "r" + UUID.randomUUID();
        UserDTO dto = new UserDTO();
        dto.setUsername(user);
        dto.setPassword("pw");
        dto.setDateOfBirth("2000-01-01");
        dto.setGender(Gender.FEMALE);
        dto.setFirstName("Rae");
        dto.setLastName("Test");
        users.createUser(dto, java.time.LocalDate.now());
        answers.clear();
        received.clear();
    }

    // ---- reminders

    @Test
    void oneReminderAtTheUsersLocalTimeHoweverOftenTheJobRuns() {
        notifications.list(user, LAGOS);
        habit("Read", "19:00", 10, MON);
        run(at(MON, "18:49", LAGOS));
        assertEquals(0, items().size());
        for (String time : List.of("18:50", "18:51", "19:00", "19:29")) run(at(MON, time, LAGOS));
        assertEquals(1, items().size());
        assertEquals("Read is planned for 7 PM", items().getFirst().title());
        assertEquals(Instant.parse("2026-06-01T17:50:00Z"), items().getFirst().createdAt()); // Lagos is UTC+1
        run(at(MON.plusDays(1), "18:50", LAGOS));
        assertEquals(2, items().size());
    }

    @Test
    void twoServersAtOnceStillMakeOneReminder() throws Exception {
        notifications.list(user, LAGOS);
        habit("Read", "19:00", 0, MON);
        UUID id = preferences.findByUserUsername(user).orElseThrow().getId();
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            Callable<Void> job = () -> {
                planner.run(id, at(MON, "19:00", LAGOS));
                return null;
            };
            for (Future<Void> run : pool.invokeAll(Collections.nCopies(6, job))) {
                try {
                    run.get();
                } catch (ExecutionException refused) {
                    // the database let only one through
                }
            }
        }
        assertEquals(1, items().size());
    }

    @Test
    void noReminderWhenDoneRestingPausedLateOrSwitchedOff() {
        notifications.list(user, LAGOS);
        UUID done = habit("Done", "19:00", 0, MON);
        CheckInRequest checkIn = new CheckInRequest();
        checkIn.setHabitId(done);
        habits.checkInToHabit(user, checkIn, MON);
        habits.pause(user, habit("Paused", "19:00", 0, MON), MON);
        habit("No reminder", "19:00", null, MON);
        habit("Earlier today", "17:00", 0, MON);
        habit("Tuesdays", "19:00", 0, MON, DayOfWeek.TUESDAY);
        run(at(MON, "19:00", LAGOS));
        assertEquals(List.of(), items());

        save(p -> p.setHabitReminders(false), LAGOS);
        habit("Read", "20:00", 0, MON);
        run(at(MON, "20:00", LAGOS));
        assertEquals(List.of(), items());
    }

    @Test
    void remindersFollowTheUserToANewTimeZone() {
        notifications.list(user, LAGOS);
        habit("Read", "19:00", 0, MON);
        ZoneId newYork = ZoneId.of("America/New_York");
        notifications.list(user, newYork);
        run(at(MON, "19:00", LAGOS));
        assertEquals(0, items().size());
        run(at(MON, "19:00", newYork));
        assertEquals(1, items().size());
    }

    @Test
    void clockChangesNeitherSkipNorRepeatAReminder() {
        ZoneId london = ZoneId.of("Europe/London");
        notifications.list(user, london);
        save(p -> { p.setQuietFrom(null); p.setQuietTo(null); }, london);
        LocalDate spring = LocalDate.of(2026, 3, 29);   // 01:00 jumps to 02:00
        LocalDate autumn = LocalDate.of(2026, 10, 25);  // 02:00 goes back to 01:00
        habit("Night shift stretch", "01:30", 0, spring.minusDays(1), spring.getDayOfWeek());
        everyMinute(spring.atStartOfDay(london).toInstant(), 4);
        assertEquals(1, items().size());
        assertEquals(Instant.parse("2026-03-29T01:30:00Z"), items().getFirst().createdAt()); // shown as 02:30 that night
        everyMinute(autumn.atStartOfDay(london).toInstant(), 5);
        assertEquals(2, items().size());
    }

    @Test
    void aReminderForJustAfterMidnightComesTheEveningBefore() {
        notifications.list(user, LAGOS);
        habit("Journal", "00:10", 30, MON, DayOfWeek.TUESDAY);
        run(at(MON, "23:40", LAGOS));
        assertEquals(1, items().size());
        run(at(MON.plusDays(1), "00:05", LAGOS));
        assertEquals(1, items().size());
    }

    // ---- follow-ups and reviews

    @Test
    void aMissIsMentionedOnceAndAtMostOnceAWeek() {
        notifications.list(user, LAGOS);
        habit("Read", null, null, MON);
        run(at(MON.plusDays(1), "10:00", LAGOS));
        assertEquals(0, items().size()); // off unless asked for

        save(p -> p.setMissedSessions(true), LAGOS);
        run(at(MON.plusDays(1), "08:59", LAGOS));
        assertEquals(0, items().size());
        for (int day = 1; day <= 7; day++) run(at(MON.plusDays(day), "09:30", LAGOS));
        assertEquals(1, items().size());
        assertEquals("No check-in for Read yesterday", items().getFirst().title());
    }

    @Test
    void theWeeklyReviewComesOnceAtTheChosenTimeIfThereIsAnythingToReview() {
        notifications.list(user, LAGOS);
        save(p -> p.setWeeklyReview(true), LAGOS);
        LocalDate sunday = MON.plusDays(6);
        run(at(sunday, "18:30", LAGOS));
        assertEquals(0, items().size());
        habit("Read", null, null, MON);
        run(at(sunday, "17:59", LAGOS));
        run(at(MON.plusDays(3), "18:30", LAGOS));
        assertEquals(0, items().size());
        run(at(sunday, "18:00", LAGOS));
        run(at(sunday, "19:00", LAGOS));
        assertEquals(List.of(NotificationType.WEEKLY_REVIEW), items().stream().map(Item::type).toList());
    }

    // ---- browser messages

    @Test
    void aReminderIsPushedOnceSignedAndEncrypted() {
        subscribe("/a");
        habit("Read", "19:00", 0, MON);
        run(at(MON, "19:00", LAGOS));
        dispatcher.sendPending(at(MON, "19:00", LAGOS));
        dispatcher.sendPending(at(MON, "19:01", LAGOS));
        assertEquals(1, received.size());
        assertEquals(List.of("aes128gcm"), received.getFirst().get("Content-encoding"));
        assertTrue(received.getFirst().get("Authorization").getFirst().startsWith("vapid t=ey"));
    }

    @Test
    void quietHoursKeepItInTheApp() {
        subscribe("/a");
        habit("Read", "23:00", 0, MON);
        run(at(MON, "23:00", LAGOS)); // default quiet hours: 22:00 to 07:00
        dispatcher.sendPending(at(MON, "23:00", LAGOS));
        assertEquals(1, items().size());
        assertEquals(0, received.size());
    }

    @Test
    void busyPushServicesAreRetriedAFewTimesAndExpiredBrowsersForgotten() {
        subscribe("/a");
        habit("Read", "19:00", 0, MON);
        run(at(MON, "19:00", LAGOS));
        answers.addAll(List.of(503, 429, 500));
        for (int i = 0; i < 6; i++) dispatcher.sendPending(at(MON, "19:0" + i, LAGOS));
        assertEquals(3, received.size());

        subscriptions.findAll().forEach(subscription -> {
            subscription.setCreatedAt(Instant.now().minusSeconds(3600));
            subscriptions.save(subscription);
        });
        habit("Run", "19:30", 0, MON);
        run(at(MON, "19:30", LAGOS));
        answers.add(410);
        dispatcher.sendPending(at(MON, "19:30", LAGOS));
        assertFalse(subscriptions.existsByUserId(userRepository.findByUsername(user).getId()));
        assertEquals(2, items().size()); // still there in the app
    }

    @Test
    void aBrowserThatJustSignedUpIsNotForgottenWhenItsPushServiceIsntReadyYet() {
        subscribe("/a");
        habit("Read", "19:00", 0, MON);
        run(at(MON, "19:00", LAGOS));
        answers.add(410);
        dispatcher.sendPending(at(MON, "19:00", LAGOS));
        assertTrue(subscriptions.existsByUserId(userRepository.findByUsername(user).getId()));
        dispatcher.sendPending(at(MON, "19:01", LAGOS));
        dispatcher.sendPending(at(MON, "19:02", LAGOS));
        assertEquals(2, received.size()); // refused once, accepted once, then left alone
    }

    @Test
    void aMessageThatCouldNotGoOutInTimeIsDropped() {
        subscribe("/a");
        habit("Read", "19:00", 0, MON);
        run(at(MON, "19:00", LAGOS));
        dispatcher.sendPending(at(MON, "20:00", LAGOS));
        assertEquals(0, received.size());
    }

    @Test
    void onlyRealPushServicesAreAccepted() {
        notifications.list(user, LAGOS);
        for (String endpoint : List.of("http://169.254.169.254/latest", "https://evil.example/x", "http://fcm.googleapis.com/x",
                "https://fcm.googleapis.com.evil.example/x", "https://fcm.googleapis.com:8443/x", "https://a@fcm.googleapis.com/x", "nonsense")) {
            assertThrows(ApiException.class, () -> notifications.subscribe(user,
                    new PushSubscriptionRequest(endpoint, BROWSER_KEY, BROWSER_AUTH)), endpoint);
        }
        assertThrows(ApiException.class, () -> notifications.subscribe(user,
                new PushSubscriptionRequest("https://fcm.googleapis.com/x" + user, "AAAA", BROWSER_AUTH)));
        notifications.subscribe(user, new PushSubscriptionRequest("https://fcm.googleapis.com/x" + user, BROWSER_KEY, BROWSER_AUTH));
    }

    // ---- helpers

    private void subscribe(String path) {
        notifications.list(user, LAGOS);
        notifications.subscribe(user, new PushSubscriptionRequest(pushHost + path + user, BROWSER_KEY, BROWSER_AUTH));
    }

    private UUID habit(String title, String time, Integer before, LocalDate today, DayOfWeek... days) {
        HabitPlanRequest plan = new HabitPlanRequest();
        plan.setTitle(title);
        plan.setScheduledDays(days.length == 0 ? EnumSet.allOf(DayOfWeek.class) : Set.of(days));
        plan.setPlannedAt(time == null ? null : LocalTime.parse(time));
        plan.setReminderMinutesBefore(before);
        return habits.createHabit(user, plan, today).getData().getHabitId();
    }

    private void save(java.util.function.Consumer<NotificationPreferencesDTO> change, ZoneId zone) {
        NotificationPreferencesDTO current = notifications.getPreferences(user, zone).getData();
        change.accept(current);
        notifications.savePreferences(user, current, zone);
    }

    private void run(Instant now) {
        planner.run(preferences.findByUserUsername(user).orElseThrow().getId(), now);
    }

    private void everyMinute(Instant from, int hours) {
        for (int minute = 0; minute < hours * 60; minute++) run(from.plus(Duration.ofMinutes(minute)));
    }

    private List<Item> items() {
        ZoneId zone = preferences.findByUserUsername(user).orElseThrow().zone();
        return notifications.list(user, zone).getData().items();
    }

    private static Instant at(LocalDate date, String time, ZoneId zone) {
        return date.atTime(LocalTime.parse(time)).atZone(zone).toInstant();
    }
}
