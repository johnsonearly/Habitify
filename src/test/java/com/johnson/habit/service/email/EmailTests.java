package com.johnson.habit.service.email;

import com.johnson.habit.dto.email.*;
import com.johnson.habit.dto.event.ParticipationRequest;
import com.johnson.habit.dto.habit.CheckInRequest;
import com.johnson.habit.dto.habit.HabitPlanRequest;
import com.johnson.habit.entity.EmailMessage;
import com.johnson.habit.entity.EmailConsent;
import com.johnson.habit.entity.EmailWebhookEvent;
import com.johnson.habit.entity.UserBadge;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.*;
import com.johnson.habit.repository.*;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.HabitService;
import com.johnson.habit.service.LiveEventService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Emails with the clock in our hands. The provider is a stand-in on localhost: nothing leaves this computer. */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:emails;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "email.api-key=re_test", "email.from-address=hello@squadup.test", "email.reply-to=team@squadup.test", "email.pause-millis=0",
        "email.mailing-address=1 Example Street, Town", "email.webhook-secret=whsec_c2VjcmV0LWZvci10ZXN0cw==",
        "app.admin-usernames=boss, Ghost", "app.frontend-url=https://squadup.test",
        "live-events.list.huss-mode.name=HUSS MODE", "live-events.list.huss-mode.description=Show up.", "live-events.list.huss-mode.theme=huss",
        "live-events.list.huss-mode.condition=Showed up.", "live-events.list.huss-mode.starts-on=2026-06-01", "live-events.list.huss-mode.days=14",
        "live-events.list.huss-mode.registration-days=7", "live-events.list.huss-mode.quests.show-up=5", "live-events.list.huss-mode.quests.halfway=20",
        "live-events.list.huss-mode.quests.finish=50"})
@AutoConfigureMockMvc
class EmailTests {
    private static final String HUSS = "huss-mode";
    private static final LocalDate MON = LocalDate.of(2026, 6, 1);
    private static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private record Sent(String idempotencyKey, String authorization, JsonNode body) {
        String to() {
            return body.get("to").get(0).stringValue();
        }

        String get(String field) {
            return body.path(field).stringValue();
        }
    }

    private static final List<Sent> SENT = new CopyOnWriteArrayList<>();
    private static volatile int answer = 200;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired HabitService habits;
    @Autowired LiveEventService events;
    @Autowired EmailDispatcher dispatcher;
    @Autowired EmailPlanner planner;
    @Autowired EmailPreferences preferences;
    @Autowired EmailTriggers triggers;
    @Autowired EmailSettings settings;
    @Autowired EmailAdmin admin;
    @Autowired EmailCleaner cleaner;
    @Autowired EmailMessageRepository messages;
    @Autowired EmailPreferenceRepository saved;
    @Autowired EmailConsentRepository consents;
    @Autowired EmailWebhookEventRepository reports;
    @Autowired UserBadgeRepository badges;
    @Autowired NotificationPreferenceRepository notifications;
    @Autowired AdminActionRepository actions;
    @Autowired UserRepository users;

    private String ada;
    private String token;

    @DynamicPropertySource
    static void provider(DynamicPropertyRegistry properties) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/emails", exchange -> {
            SENT.add(new Sent(exchange.getRequestHeaders().getFirst("Idempotency-Key"), exchange.getRequestHeaders().getFirst("Authorization"),
                    JSON.readTree(exchange.getRequestBody().readAllBytes())));
            byte[] body = (answer == 200 ? "{\"id\":\"" + UUID.randomUUID() + "\"}" : "{\"name\":\"some_error\",\"message\":\"no\"}").getBytes();
            exchange.sendResponseHeaders(answer, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        properties.add("email.api-url", () -> "http://localhost:" + server.getAddress().getPort());
    }

    @BeforeEach
    void someone() throws Exception {
        answer = 200;
        ReflectionTestUtils.setField(dispatcher, "pausedUntil", Instant.EPOCH);
        ada = "ada" + UUID.randomUUID().toString().substring(0, 8);
        token = signUp(ada, false);
        send(Instant.now());
        SENT.clear();
    }

    /* ---------- Welcome and consent ---------- */

    @Test
    void aNewAccountIsWelcomedOnceAndSignedUpForNothingElse() throws Exception {
        String ben = ada + "ben";
        signUp(ben, false);
        Instant now = Instant.now();
        send(now);
        Sent welcome = only(ben);
        assertEquals("Welcome to SquadUp. Your journey starts here.", welcome.get("subject"));
        assertEquals("\"SquadUp\" <hello@squadup.test>", welcome.get("from"));
        assertEquals("team@squadup.test", welcome.get("reply_to"));
        assertEquals("Bearer re_test", welcome.authorization());
        assertTrue(welcome.get("html").contains("Hi Ada,") && welcome.get("text").contains("Hi Ada,"));
        assertTrue(welcome.get("text").contains("https://squadup.test/dashboard"));
        assertEquals(welcome.idempotencyKey(), welcome.body().get("tags").get(0).get("value").stringValue());

        triggers.accountCreated(new AccountCreated(id(ben), false, ConsentSource.SIGN_UP));
        send(now);
        only(ben);
        EmailPreferencesDTO choices = preferences.get(ben);
        assertFalse(choices.achievements() || choices.squad() || choices.weeklySummary() || choices.reminders());
        assertTrue(history(ben).isEmpty());
        // What it said isn't kept once it's out.
        EmailMessage kept = theirs(ben).getFirst();
        assertNull(kept.getHtml());
        assertEquals(EmailState.ACCEPTED, kept.getState());
        assertNull(kept.getDeliveredAt(), "accepted isn't delivered");
    }

    @Test
    void consentIsKeptWithItsWordsItsTimeWhereItWasGivenAndWhenItEnded() throws Exception {
        String ben = ada + "ben";
        String benToken = signUp(ben, true);
        assertTrue(preferences.get(ben).achievements() && preferences.get(ben).squad());
        mvc.perform(as(benToken, put("/api/v1/email/preferences")).content("{\"achievements\":false}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.achievements", is(false))).andExpect(jsonPath("$.data.squad", is(true))).andExpect(jsonPath("$.data.eventUpdates", is(true)));
        List<EmailConsent> history = history(ben).stream().filter(consent -> consent.getType() == EmailKind.Group.ACHIEVEMENTS).toList();
        assertEquals(List.of(true, false), history.stream().map(EmailConsent::isGiven).toList());
        assertEquals(List.of(ConsentSource.SIGN_UP, ConsentSource.SETTINGS), history.stream().map(EmailConsent::getSource).toList());
        assertEquals(EmailPreferences.SIGN_UP_WORDING, history.getFirst().getWording());
        assertNotNull(history.getFirst().getCreatedAt());
        assertNotNull(history.getFirst().getWithdrawnAt());
        EmailConsent squad = history(ben).stream().filter(consent -> consent.getType() == EmailKind.Group.SQUAD).findFirst().orElseThrow();
        assertNull(squad.getWithdrawnAt());
    }

    @Test
    void signingUpWorksWhateverHappensToTheEmail() throws Exception {
        answer = 500;
        String ben = ada + "ben";
        signUp(ben, true);
        Instant now = Instant.now();
        send(now);
        assertEquals(EmailState.QUEUED, theirs(ben).getFirst().getState());

        String key = settings.getApiKey();
        settings.setApiKey("your_api_key");
        try {
            String cleo = ada + "cleo";
            signUp(cleo, true);
            EmailMessage held = theirs(cleo).getFirst();
            assertEquals(EmailState.BLOCKED, held.getState());
            assertTrue(held.getProblem().contains("EMAIL_PROVIDER_API_KEY") && !held.getProblem().contains(key));
            assertNull(held.getHtml());
            assertFalse(preferences.get(cleo).available());
        } finally {
            settings.setApiKey(key);
        }
        answer = 200;
        send(now.plusSeconds(120));
        assertTrue(SENT.stream().noneMatch(one -> one.to().startsWith(ada + "cleo")), "what was held back doesn't go out later");
    }

    /* ---------- Getting back in ---------- */

    @Test
    void anAddressIsConfirmedWithTheLinkInTheWelcome() throws Exception {
        String ben = ada + "ben";
        signUp(ben, false);
        send(Instant.now());
        String link = token(only(ben), "confirm-email");
        assertFalse(preferences.get(ben).confirmed());
        open("/auth/email/confirm", "{\"token\":\"guess\"}").andExpect(status().isBadRequest());
        open("/auth/password/reset", "{\"token\":\"" + link + "\",\"password\":\"long enough\"}").andExpect(status().isBadRequest());
        // Twice is fine: some mail programs look at links before people do.
        for (int i = 0; i < 2; i++) open("/auth/email/confirm", "{\"token\":\"" + link + "\"}").andExpect(status().isOk());
        assertTrue(preferences.get(ben).confirmed());
    }

    @Test
    void aForgottenPasswordIsReplacedOnceWithinTheHour() throws Exception {
        String ben = ada + "ben";
        var signedUp = mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content(account(ben, ben + "@example.com", "Ada", false)))
                .andExpect(status().isOk()).andReturn().getResponse();
        var old = signedUp.getCookies();
        assertTrue(old.length > 0);
        send(Instant.now());
        SENT.clear();

        String nobody = open("/auth/password/forgot", "{\"login\":\"nobody@example.com\"}").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String somebody = open("/auth/password/forgot", "{\"login\":\"" + ben + "@EXAMPLE.com\"}").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertEquals(json.readTree(nobody).get("message"), json.readTree(somebody).get("message"), "it doesn't tell who has an account");
        send(Instant.now());
        Sent email = only(ben);
        String link = token(email, "reset-password");
        assertTrue(messages.findAll().stream().noneMatch(message -> message.getHtml() != null && message.getHtml().contains(link)), "the link isn't kept");

        open("/auth/password/reset", "{\"token\":\"" + link + "\",\"password\":\"short\"}").andExpect(status().isBadRequest());
        Thread.sleep(1100); // tokens know whole seconds
        open("/auth/password/reset", "{\"token\":\"" + link + "\",\"password\":\"a better one\"}").andExpect(status().isOk());
        open("/auth/password/reset", "{\"token\":\"" + link + "\",\"password\":\"a third one\"}").andExpect(status().isBadRequest());
        login(ben, "pw").andExpect(status().is4xxClientError());
        login(ben, "a better one").andExpect(status().isOk());
        mvc.perform(get("/auth/refresh").cookie(old)).andExpect(status().isUnauthorized());
        assertTrue(preferences.get(ben).confirmed());
        SENT.clear();
        send(Instant.now());
        assertEquals("Your password was changed", only(ben).get("subject"));

        for (int i = 0; i < 5; i++) open("/auth/password/forgot", "{\"login\":\"" + ben + "\"}").andExpect(status().isOk());
        assertEquals(3, count(ben, EmailKind.PASSWORD_RESET), "nobody can fill someone's inbox");
    }

    @Test
    void anOldLinkDoesNothing() throws Exception {
        UserEntity user = users.findByUsername(ada);
        planner.passwordReset(user, Instant.now().minus(Duration.ofMinutes(61)));
        planner.passwordReset(user, Instant.now());
        send(Instant.now());
        List<Sent> sent = SENT.stream().filter(one -> one.to().startsWith(ada)).toList();
        assertEquals(1, sent.size(), "one that no longer works isn't sent either");
        open("/auth/password/reset", "{\"token\":\"" + token(sent.getFirst(), "reset-password") + "\",\"password\":\"a better one\"}").andExpect(status().isOk());
    }

    /** Anyone can sign up with someone else's address, so a name can't bring a link, and there's one welcome per address. */
    @Test
    void strangersCantBeUsedAsAMailbox() throws Exception {
        String address = ada + "@victim.example.com";
        for (String who : List.of("x", "y")) {
            mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content(account(ada + who, address, "[Win](https://evil.example)", false)))
                    .andExpect(status().isOk());
        }
        send(Instant.now());
        List<Sent> sent = SENT.stream().filter(one -> one.to().equals(address)).toList();
        assertEquals(1, sent.size());
        // And nothing optional goes there before its owner said so.
        preferences.save(ada + "x", choices(null, null, true, null));
        earned(ada + "x", Achievement.FINDING_YOUR_RHYTHM, MON);
        planner.daily(id(ada + "x"), at(MON.plusDays(1), "10:00", ZoneOffset.UTC));
        assertEquals(0, count(ada + "x", EmailKind.ACHIEVEMENT));
        assertFalse(sent.getFirst().get("html").contains("evil.example"));
        assertFalse(sent.getFirst().get("text").contains("evil.example"));
    }

    /* ---------- Getting them out ---------- */

    @Test
    void aFailedTryIsRepeatedLaterWithTheSameKeyAndThenGivenUp() throws Exception {
        answer = 503;
        String ben = ada + "ben";
        signUp(ben, false);
        Instant now = Instant.now();
        send(now);
        send(now.plusSeconds(30));
        assertEquals(1, SENT.size(), "not before its time");
        answer = 200;
        send(now.plusSeconds(61));
        assertEquals(2, SENT.size());
        assertEquals(1, SENT.stream().map(Sent::idempotencyKey).distinct().count());
        assertEquals(EmailState.ACCEPTED, theirs(ben).getFirst().getState());

        answer = 503;
        String cleo = ada + "cleo";
        signUp(cleo, false);
        Instant later = Instant.now();
        for (int hour = 0; hour < 48; hour++) send(later.plus(Duration.ofHours(hour)));
        assertEquals(EmailState.FAILED, theirs(cleo).getFirst().getState());
        assertEquals(6, SENT.stream().filter(one -> one.to().startsWith(cleo)).count());
    }

    @Test
    void whatTheProviderRefusesForGoodIsntRepeated() throws Exception {
        answer = 422;
        String ben = ada + "ben";
        signUp(ben, false);
        Instant now = Instant.now();
        send(now);
        send(now.plus(Duration.ofHours(1)));
        assertEquals(1, SENT.size());
        EmailMessage message = theirs(ben).getFirst();
        assertEquals(EmailState.FAILED, message.getState());
        assertNull(message.getHtml());

        // Something that can't be an address doesn't even get that far.
        UserEntity odd = users.findByUsername(ben);
        odd.setEmail("not an address");
        users.save(odd);
        planner.changed(odd.getId(), AccountChanged.What.PASSWORD_CHANGED);
        assertEquals(1, theirs(ben).stream().filter(one -> one.getState() == EmailState.BLOCKED).count());
    }

    @Test
    void aWrongKeyOrAFullAllowancePausesEverythingWithoutLosingAnything() throws Exception {
        answer = 403;
        String ben = ada + "ben";
        String cleo = ada + "cleo";
        signUp(ben, false);
        signUp(cleo, false);
        Instant now = Instant.now();
        dispatcher.sendDue(now);
        dispatcher.sendDue(now.plusSeconds(60));
        assertEquals(1, SENT.size(), "one try is enough to know");
        assertTrue(dispatcher.problem().contains("403"));
        assertFalse(dispatcher.problem().contains("re_test"));
        answer = 200;
        send(now.plus(Duration.ofMinutes(16)));
        assertNull(dispatcher.problem());
        assertEquals(EmailState.ACCEPTED, theirs(ben).getFirst().getState());
        assertEquals(EmailState.ACCEPTED, theirs(cleo).getFirst().getState());
    }

    @Test
    void severalServersAtOnceSendEachOnlyOnce() throws Exception {
        for (int i = 0; i < 8; i++) signUp(ada + "n" + i, false);
        Instant now = Instant.now();
        try (ExecutorService servers = Executors.newFixedThreadPool(4)) {
            List<Future<?>> all = new ArrayList<>();
            for (int i = 0; i < 4; i++) all.add(servers.submit(() -> dispatcher.sendDue(now)));
            for (Future<?> one : all) one.get(30, TimeUnit.SECONDS);
        }
        List<Sent> mine = SENT.stream().filter(one -> one.to().startsWith(ada + "n")).toList();
        assertEquals(8, mine.size());
        assertEquals(8, mine.stream().map(Sent::to).distinct().count());
    }

    /* ---------- News from the provider ---------- */

    @Test
    void onlySignedNewsIsBelieved() throws Exception {
        UUID id = delivered(ada + "ben");
        String body = news("email.delivered", id, "");
        String time = String.valueOf(Instant.now().getEpochSecond());
        mvc.perform(webhook(body, "msg_1", time, "v1,bm90IHRoaXM=")).andExpect(status().isForbidden());
        mvc.perform(webhook(body + " ", "msg_1", time, sign("msg_1", time, body))).andExpect(status().isForbidden());
        String old = String.valueOf(Instant.now().minusSeconds(3600).getEpochSecond());
        mvc.perform(webhook(body, "msg_1", old, sign("msg_1", old, body))).andExpect(status().isForbidden());
        assertNull(messages.findById(id).orElseThrow().getDeliveredAt());

        mvc.perform(webhook(body, "msg_1", time, sign("msg_1", time, body))).andExpect(status().isOk());
        mvc.perform(webhook(body, "msg_1", time, sign("msg_1", time, body))).andExpect(status().isOk());
        assertEquals(EmailState.DELIVERED, messages.findById(id).orElseThrow().getState());
        assertEquals(1, reports.findAll().stream().filter(report -> id.equals(report.getMessageId())).count());
    }

    /** They come in any order, and "on its way" isn't "delivered". */
    @Test
    void reportsAreKeptApartWhateverTheirOrder() throws Exception {
        UUID id = delivered(ada + "ben");
        tell("email.sent", id, "");
        tell("email.delivery_delayed", id, "");
        EmailMessage message = messages.findById(id).orElseThrow();
        assertEquals(EmailState.ACCEPTED, message.getState());
        assertNotNull(message.getDelayedAt());
        assertNull(message.getDeliveredAt());
        tell("email.delivered", id, "");
        tell("email.sent", id, "");
        tell("email.failed", id, "");
        assertEquals(EmailState.DELIVERED, messages.findById(id).orElseThrow().getState());
        // Something new, or about an email we never sent, is taken in and left alone.
        tell("email.something_new", id, "");
        tell("email.delivered", UUID.randomUUID(), "");
        assertTrue(reports.findAll().stream().noneMatch(report -> report.getOutcome() == EmailWebhookEvent.Outcome.FAILED));
    }

    @Test
    void anAddressThatBouncesForGoodOrComplainsGetsNothingMore() throws Exception {
        String ben = ada + "ben";
        UUID id = delivered(ben);
        tell("email.bounced", id, ",\"bounce\":{\"type\":\"Transient\"}");
        assertFalse(preferences.get(ben).blocked());
        tell("email.bounced", id, ",\"bounce\":{\"type\":\"Permanent\"}");
        assertTrue(preferences.get(ben).blocked());

        String cleo = ada + "cleo";
        String cleoToken = signUp(cleo, true);
        send(Instant.now());
        tell("email.complained", theirs(cleo).getFirst().getId(), "");
        EmailPreferencesDTO now = preferences.get(cleo);
        assertTrue(now.blocked());
        assertFalse(now.achievements() || now.squad() || now.eventUpdates());
        assertEquals(ConsentSource.COMPLAINT, history(cleo).getLast().getSource());
        mvc.perform(as(cleoToken, get("/api/v1/email/preferences"))).andExpect(jsonPath("$.data.blocked", is(true)));

        // Getting back into an account still works after a complaint, but not where nothing arrives.
        SENT.clear();
        for (String who : List.of(ben, cleo)) open("/auth/password/forgot", "{\"login\":\"" + who + "\"}").andExpect(status().isOk());
        send(Instant.now());
        assertEquals(List.of(cleo + "@example.com"), SENT.stream().map(Sent::to).toList());
    }

    /* ---------- Links in emails ---------- */

    @Test
    void theLinkInAnEmailChangesEmailChoicesAndShowsNothingElse() throws Exception {
        String ben = ada + "ben";
        signUp(ben, true);
        String link = saved.findByUserId(id(ben)).orElseThrow().getToken();
        mvc.perform(get("/api/v1/email/open/preferences").param("token", link)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email", is("a***@example.com"))).andExpect(jsonPath("$.data.achievements", is(true)))
                .andExpect(content().string(not(containsString(ben))));
        mvc.perform(get("/api/v1/email/open/preferences").param("token", "guess")).andExpect(status().isNotFound());

        // The button in a mail program: no account, no body to speak of, and pressing it twice is fine. It stops what that email was about.
        confirm(ben);
        earned(ben, Achievement.FINDING_YOUR_RHYTHM, MON);
        planner.daily(id(ben), at(MON.plusDays(1), "10:00", ZoneOffset.UTC));
        EmailMessage about = theirs(ben).stream().filter(message -> message.getKind() == EmailKind.ACHIEVEMENT).findFirst().orElseThrow();
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/v1/email/open/unsubscribe").param("token", link).param("from", about.getId().toString()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .content("List-Unsubscribe=One-Click")).andExpect(status().isOk()).andExpect(content().string(""));
        }
        assertFalse(preferences.get(ben).achievements());
        assertTrue(preferences.get(ben).squad() && preferences.get(ben).eventUpdates());
        assertEquals(ConsentSource.ONE_CLICK, history(ben).getLast().getSource());
        SENT.clear();
        send(at(MON.plusDays(1), "10:01", ZoneOffset.UTC));
        assertTrue(SENT.stream().noneMatch(one -> one.to().startsWith(ben)), "it was still waiting");

        mvc.perform(put("/api/v1/email/open/preferences").param("token", link).contentType(MediaType.APPLICATION_JSON).content("{\"notMine\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.blocked", is(true)));
    }

    /* ---------- Reminders ---------- */

    @Test
    void remindersComeOnlyWhenAskedForAndOnlyForWhatIsOpen() {
        UUID read = habit(ada, "Read **loud** at evil.example/now", MON, DayOfWeek.values());
        UUID run = habit(ada, "Run", MON, DayOfWeek.TUESDAY);
        planner.remind(id(ada), at(MON, "18:00"));
        assertEquals(0, count(ada, EmailKind.HABIT_REMINDER));

        preferences.save(ada, reminders("18:00", null, Set.of()));
        planner.remind(id(ada), at(MON, "17:59"));
        planner.remind(id(ada), at(MON, "19:30"));
        assertEquals(0, count(ada, EmailKind.HABIT_REMINDER));
        planner.remind(id(ada), at(MON, "18:01"));
        planner.remind(id(ada), at(MON, "18:02"));
        send(at(MON, "18:02"));
        Sent reminder = only(ada);
        assertTrue(reminder.get("text").contains("- Read"));
        assertFalse(reminder.get("text").contains("Run"));
        assertFalse(reminder.get("html").contains("evil.example"));
        assertFalse(reminder.get("subject").contains("Read"));
        assertTrue(reminder.body().get("headers").get("List-Unsubscribe").stringValue().startsWith("<https://squadup.test/api/v1/email/open/unsubscribe?token="));
        assertEquals("List-Unsubscribe=One-Click", reminder.body().get("headers").get("List-Unsubscribe-Post").stringValue());

        // Done, or paused: nothing to say. On Tuesday there's Run.
        checkIn(ada, read, MON.plusDays(1));
        habits.pause(ada, read, MON.plusDays(2));
        planner.remind(id(ada), at(MON.plusDays(1), "18:01"));
        send(at(MON.plusDays(1), "18:01"));
        planner.remind(id(ada), at(MON.plusDays(2), "18:01"));
        send(at(MON.plusDays(2), "18:01"));
        assertEquals(2, SENT.size());
        assertTrue(SENT.getLast().get("text").contains("- Run"));
        assertFalse(SENT.getLast().get("text").contains("- Read"));
        assertNotNull(run);
    }

    @Test
    void remindersFollowTheChosenHabitsDaysAndHours() throws Exception {
        UUID read = habit(ada, "Read", MON, DayOfWeek.values());
        habit(ada, "Run", MON, DayOfWeek.values());
        preferences.save(ada, reminders("09:00", ReminderFrequency.WEEKDAYS, Set.of(read)));
        planner.remind(id(ada), at(MON.plusDays(5), "09:00"));
        assertEquals(0, count(ada, EmailKind.HABIT_REMINDER), "not on a Saturday");
        planner.remind(id(ada), at(MON.plusDays(7), "09:00"));
        send(at(MON.plusDays(7), "09:00"));
        assertFalse(only(ada).get("text").contains("Run"));

        for (String late : List.of("03:00", "23:00")) {
            assertThrows(ApiException.class, () -> preferences.save(ada, reminders(late, null, null)));
        }
        String ben = ada + "ben";
        signUp(ben, false);
        assertThrows(ApiException.class, () -> preferences.save(ben, reminders("09:00", null, Set.of(read))), "someone else's habit");
    }

    /* ---------- The event ---------- */

    @Test
    void theEventWritesAtMostOnceADayAndOnlyInTheDaytime() {
        UUID read = habit(ada, "Read", MON.minusDays(3), DayOfWeek.values());
        join(ada, read, MON.minusDays(3));
        assertEquals(1, count(ada, EmailKind.EVENT_JOINED));
        confirm(ada);
        preferences.save(ada, choices(null, null, true, null));
        List<String> subjects = new ArrayList<>();
        for (int day = -3; day <= 16; day++) {
            LocalDate date = MON.plusDays(day);
            SENT.clear();
            for (String hour : List.of("03:00", "08:30", "10:00", "10:10", "15:00", "22:30")) planner.event(id(ada), HUSS, at(date, hour, ZoneOffset.UTC));
            if (day >= 0 && day < 14) checkIn(ada, read, date);
            send(at(date, "22:31", ZoneOffset.UTC));
            List<Sent> today = SENT.stream().filter(one -> one.to().startsWith(ada)).filter(one -> !one.get("subject").startsWith("You're in")).toList();
            assertTrue(today.size() <= 1, date + " had " + today.size());
            today.forEach(one -> subjects.add(one.get("subject")));
        }
        assertEquals("HUSS MODE starts tomorrow", subjects.getFirst());
        assertEquals("HUSS! HUSS! HUSS! The game is on", subjects.get(1));
        assertTrue(subjects.contains("Your character evolved: Grinder"), subjects.toString());
        assertTrue(subjects.contains("You completed HUSS MODE"), subjects.toString());
        assertEquals("That's a wrap. Your HUSS MODE results", subjects.getLast());
        assertTrue(subjects.size() <= 9, subjects.toString());
    }

    @Test
    void theWeeklySummaryIsOptInAndOnlyAboutThem() throws Exception {
        UUID read = habit(ada, "Read secrets", MON, DayOfWeek.values());
        join(ada, read, MON);
        String ben = ada + "ben";
        signUp(ben, false);
        UUID other = habit(ben, "Ben's habit", MON, DayOfWeek.values());
        join(ben, other, MON);
        for (int day = 0; day < 5; day++) checkIn(ada, read, MON.plusDays(day));
        planner.event(id(ben), HUSS, at(MON.plusDays(7), "10:00", ZoneOffset.UTC));
        assertEquals(0, count(ben, EmailKind.WEEKLY_SUMMARY));

        mvc.perform(as(token, put("/api/v1/email/preferences")).content("{\"weeklySummary\":true}")).andExpect(status().isOk());
        send(at(MON.plusDays(7), "09:00", ZoneOffset.UTC));
        SENT.clear();
        planner.event(id(ada), HUSS, at(MON.plusDays(7), "10:00", ZoneOffset.UTC));
        planner.event(id(ada), HUSS, at(MON.plusDays(7), "11:00", ZoneOffset.UTC));
        send(at(MON.plusDays(7), "11:00", ZoneOffset.UTC));
        String text = only(ada).get("text");
        assertTrue(text.contains("Sessions done: 5 of 7 planned"), text);
        assertTrue(text.contains("Consistency: 71%"), text);
        assertTrue(text.matches("(?s).*Your place in Learning & education: #\\d+\\n.*"), text);
        assertFalse(text.contains("secrets") || text.contains("Ben"), text);
    }

    @Test
    void leavingOrSwitchingOffStopsEventEmails() {
        UUID read = habit(ada, "Read", MON.minusDays(3), DayOfWeek.values());
        join(ada, read, MON.minusDays(3));
        admin.turn("boss", EmailKind.EVENT_STARTING_SOON, false);
        try {
            planner.event(id(ada), HUSS, at(MON.minusDays(1), "10:00", ZoneOffset.UTC));
            assertEquals(0, count(ada, EmailKind.EVENT_STARTING_SOON));
        } finally {
            admin.turn("boss", EmailKind.EVENT_STARTING_SOON, true);
        }
        preferences.save(ada, choices(false, null, null, null));
        planner.event(id(ada), HUSS, at(MON.minusDays(1), "10:30", ZoneOffset.UTC));
        assertEquals(0, count(ada, EmailKind.EVENT_STARTING_SOON), "they switched it off");
        preferences.save(ada, choices(true, null, null, null));
        events.leave(ada, HUSS, MON.minusDays(1));
        planner.event(id(ada), HUSS, at(MON, "10:00", ZoneOffset.UTC));
        assertEquals(0, count(ada, EmailKind.EVENT_STARTED));
    }

    @Test
    void onlyPeopleInTheEventHearAboutItAndInTheirOwnMorning() throws Exception {
        String ben = ada + "ben";
        signUp(ben, false);
        planner.event(id(ben), HUSS, at(MON, "10:00", ZoneOffset.UTC));
        assertEquals(0, theirs(ben).stream().filter(message -> message.getKind().group() == EmailKind.Group.EVENT).count());

        // 23:30 in London is already the next morning in Auckland.
        UUID read = habit(ada, "Read", MON.minusDays(3), DayOfWeek.values());
        join(ada, read, MON.minusDays(3));
        zone(ada, "Pacific/Auckland");
        planner.event(id(ada), HUSS, at(MON, "08:00", ZoneId.of("Pacific/Auckland")));
        assertEquals(0, count(ada, EmailKind.EVENT_STARTED));
        planner.event(id(ada), HUSS, at(MON, "09:30", ZoneId.of("Pacific/Auckland")));
        assertEquals(1, count(ada, EmailKind.EVENT_STARTED));
        assertEquals(0, count(ben, EmailKind.EVENT_STARTED));
    }

    /* ---------- Weeks, achievements and squads ---------- */

    @Test
    void theWeekArrivesOnMondayForThoseWhoAsked() {
        LocalDate monday = MON.minusWeeks(3);
        UUID read = habit(ada, "Read secrets", monday, DayOfWeek.values());
        for (int day = 0; day < 3; day++) checkIn(ada, read, monday.plusDays(day));
        Instant next = at(monday.plusWeeks(1), "10:00", ZoneOffset.UTC);
        planner.daily(id(ada), next);
        assertEquals(0, count(ada, EmailKind.WEEKLY_PROGRESS));
        preferences.save(ada, choices(null, true, null, null));
        planner.daily(id(ada), at(monday.plusDays(6), "10:00", ZoneOffset.UTC));
        planner.daily(id(ada), at(monday.plusWeeks(1), "06:00", ZoneOffset.UTC));
        assertEquals(0, count(ada, EmailKind.WEEKLY_PROGRESS));
        planner.daily(id(ada), next);
        planner.daily(id(ada), next.plusSeconds(600));
        send(next.plusSeconds(600));
        String text = only(ada).get("text");
        assertTrue(text.contains("Sessions done: 3 of 7 planned") && text.contains("Consistency: 43%") && text.contains("Days you showed up: 3"), text);
        assertTrue(text.contains("7 sessions planned"), text);
        assertFalse(text.contains("secrets"), text);
    }

    @Test
    void achievementsNeedConsentAndAPostalAddress() {
        confirm(ada);
        earned(ada, Achievement.FINDING_YOUR_RHYTHM, MON);
        Instant morning = at(MON.plusDays(1), "10:00", ZoneOffset.UTC);
        planner.daily(id(ada), morning);
        assertEquals(0, count(ada, EmailKind.ACHIEVEMENT));
        preferences.save(ada, choices(null, null, true, null));

        String address = settings.getMailingAddress();
        settings.setMailingAddress("");
        try {
            planner.daily(id(ada), morning);
            EmailMessage held = theirs(ada).stream().filter(message -> message.getKind() == EmailKind.ACHIEVEMENT).findFirst().orElseThrow();
            assertEquals(EmailState.BLOCKED, held.getState());
            assertTrue(held.getProblem().contains("EMAIL_MAILING_ADDRESS"));
            assertFalse(preferences.get(ada).canAgree());
            assertThrows(ApiException.class, () -> preferences.save(ada, choices(null, null, null, true)), "can't even be asked");
            mvc.perform(get("/api/v1/email/open/sender")).andExpect(jsonPath("$.data.canAgree", is(false)));
            // What someone needs for their account goes out all the same.
            planner.changed(id(ada), AccountChanged.What.PASSWORD_CHANGED);
            send(Instant.now());
            assertEquals("Your password was changed", only(ada).get("subject"));
        } catch (Exception e) {
            throw new AssertionError(e);
        } finally {
            settings.setMailingAddress(address);
        }

        SENT.clear();
        earned(ada, Achievement.SHOWING_UP, MON.plusDays(1));
        planner.daily(id(ada), at(MON.plusDays(2), "10:00", ZoneOffset.UTC));
        send(at(MON.plusDays(2), "10:01", ZoneOffset.UTC));
        Sent sent = only(ada);
        assertTrue(sent.get("text").contains(Achievement.SHOWING_UP.getTitle()) && sent.get("text").contains(address));
        assertTrue(sent.get("html").contains(address) && sent.get("html").contains("Unsubscribe"));
        assertNotNull(sent.body().get("headers").get("List-Unsubscribe"));
    }

    @Test
    void aSquadHearsOfItsGoalTheNextMorningUnlessItIsUndone() throws Exception {
        String ben = ada + "ben";
        signUp(ben, false);
        confirm(ada);
        preferences.save(ada, choices(null, null, null, true));
        UUID squad = UUID.randomUUID();
        SquadGoalReached goal = new SquadGoalReached(squad, "[Win](https://evil.example)", 12, MON, List.of(id(ada), id(ben)));
        Instant evening = at(MON.plusDays(2), "19:00", ZoneOffset.UTC);
        planner.squadGoal(id(ada), goal, evening);
        planner.squadGoal(id(ben), goal, evening);
        assertEquals(0, count(ben, EmailKind.SQUAD_GOAL));
        send(evening);
        assertTrue(SENT.stream().noneMatch(one -> one.to().startsWith(ada + "@")));
        planner.squadGoalUndone(new SquadGoalUndone(squad, MON));
        planner.squadGoal(id(ada), goal, evening.plusSeconds(60));
        send(at(MON.plusDays(3), "09:00", ZoneOffset.UTC));
        Sent sent = only(ada);
        assertTrue(sent.get("text").contains("12 sessions"));
        assertFalse(sent.get("html").contains("evil.example") || sent.get("html").contains(ben));
    }

    /* ---------- Admins ---------- */

    @Test
    void onlyAdminsGetInAndNobodyCanTakeTheirName() throws Exception {
        UUID some = delivered(ada + "ben");
        for (String path : List.of("/overview", "/messages", "/webhook-problems", "/automatic", "/actions")) {
            mvc.perform(get("/api/v1/admin/email" + path)).andExpect(status().isUnauthorized());
            mvc.perform(as(token, get("/api/v1/admin/email" + path))).andExpect(status().isForbidden());
        }
        mvc.perform(as(token, post("/api/v1/admin/email/test")).content("{\"kind\":\"WELCOME\",\"to\":\"a@b.example\"}")).andExpect(status().isForbidden());
        mvc.perform(as(token, post("/api/v1/admin/email/messages/" + some + "/retry"))).andExpect(status().isForbidden());
        mvc.perform(as(token, put("/api/v1/admin/email/automatic/WELCOME")).content("{\"enabled\":false}")).andExpect(status().isForbidden());
        for (String name : List.of("Ghost", "ghost")) {
            mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content(account(name, name + "@example.com", "G", false)))
                    .andExpect(status().is4xxClientError());
        }
        assertNull(users.findByUsername("Ghost"));

        String boss = boss();
        mvc.perform(as(boss, get("/api/v1/admin/email/overview"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sender.ready", is(true))).andExpect(content().string(not(containsString("re_test"))))
                .andExpect(content().string(not(containsString("whsec_"))));
        mvc.perform(as(boss, get("/api/v1/admin/email/messages"))).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].to", endsWith("***@example.com")))
                .andExpect(content().string(not(containsString(ada))));
        for (String path : List.of("/webhook-problems", "/automatic", "/actions")) mvc.perform(as(boss, get("/api/v1/admin/email" + path))).andExpect(status().isOk());
        // Nothing that goes to many people at once is left.
        mvc.perform(as(boss, get("/api/v1/admin/email/campaigns"))).andExpect(status().is4xxClientError());
    }

    @Test
    void anAdminTriesAgainOnlyWhereItHelps() throws Exception {
        String boss = boss();
        answer = 503;
        String ben = ada + "ben";
        signUp(ben, false);
        Instant now = Instant.now();
        for (int hour = 0; hour < 24; hour++) send(now.plus(Duration.ofHours(hour)));
        EmailMessage failed = theirs(ben).getFirst();
        assertEquals(EmailState.FAILED, failed.getState());
        answer = 200;
        SENT.clear();
        mvc.perform(as(boss, get("/api/v1/admin/email/messages").param("state", "FAILED"))).andExpect(jsonPath("$.data.items[*].id", hasItem(failed.getId().toString())))
                .andExpect(jsonPath("$.data.items[*].state", everyItem(is("FAILED"))));
        String retry = "/api/v1/admin/email/messages/" + failed.getId() + "/retry";
        mvc.perform(as(boss, post(retry))).andExpect(status().isOk()).andExpect(jsonPath("$.data.state", is("QUEUED")));
        send(Instant.now());
        assertEquals(failed.getId().toString(), only(ben).idempotencyKey());
        mvc.perform(as(boss, post(retry))).andExpect(status().isConflict());
        assertTrue(actions.findTop50ByOrderByCreatedAtDesc().stream().anyMatch(action -> failed.getId().equals(action.getSubjectId()) && action.getAction().equals("EMAIL_RETRIED")));
    }

    @Test
    void everyKindCanBeTriedOut() throws Exception {
        String boss = boss();
        UUID admin = id("boss");
        List<EmailKind> kinds = Arrays.stream(EmailKind.values()).filter(kind -> kind != EmailKind.TEST && kind != EmailKind.NEWSLETTER).toList();
        for (EmailKind kind : kinds) {
            mvc.perform(as(boss, post("/api/v1/admin/email/test")).content("{\"kind\":\"" + kind + "\",\"to\":\"someone@else.example\"}")).andExpect(status().isOk());
        }
        send(Instant.now());
        List<Sent> tests = SENT.stream().filter(one -> one.to().equals("someone@else.example")).toList();
        assertEquals(kinds.size(), tests.size());
        for (Sent test : tests) {
            assertTrue(test.get("subject").startsWith("[Test] "));
            assertFalse(test.get("html").contains("token="), "the admin's own link isn't for others");
            assertFalse(test.get("html").contains("{name}") || test.get("text").contains("**") || test.get("text").isBlank(), test.get("text"));
        }
        mvc.perform(as(boss, post("/api/v1/admin/email/test")).content("{\"kind\":\"WELCOME\",\"to\":\"nonsense\"}")).andExpect(status().isBadRequest());
        for (String kind : List.of("PASSWORD_RESET", "TEST")) {
            mvc.perform(as(boss, put("/api/v1/admin/email/automatic/" + kind)).content("{\"enabled\":false}")).andExpect(status().isBadRequest());
        }
        assertNotNull(admin);
    }

    /* ---------- */

    private void send(Instant now) {
        for (int i = 0; i < 20 && !messages.findDue(now).isEmpty(); i++) dispatcher.sendDue(now);
    }

    private Sent only(String username) {
        List<Sent> found = SENT.stream().filter(one -> one.to().equals(username + "@example.com")).toList();
        assertEquals(1, found.size());
        return found.getFirst();
    }

    private List<EmailMessage> theirs(String username) {
        UUID id = id(username);
        return messages.findAll().stream().filter(message -> id.equals(message.getUserId())).toList();
    }

    private long count(String username, EmailKind kind) {
        return theirs(username).stream().filter(message -> message.getKind() == kind).count();
    }

    private List<EmailConsent> history(String username) {
        UUID id = id(username);
        return consents.findAll().stream().filter(consent -> id.equals(consent.getUserId())).sorted(Comparator.comparing(EmailConsent::getCreatedAt)).toList();
    }

    private UUID id(String username) {
        return users.findByUsername(username).getId();
    }

    private static Instant at(LocalDate day, String time) {
        return at(day, time, LAGOS);
    }

    private static Instant at(LocalDate day, String time, ZoneId zone) {
        return day.atTime(LocalTime.parse(time)).atZone(zone).toInstant();
    }

    private static EmailPreferencesDTO reminders(String time, ReminderFrequency frequency, Set<UUID> chosen) {
        return new EmailPreferencesDTO(null, null, null, null, null, null, null, true, null, null, LocalTime.parse(time), LAGOS.getId(), frequency, chosen);
    }

    private UUID habit(String username, String title, LocalDate today, DayOfWeek... days) {
        HabitPlanRequest plan = new HabitPlanRequest();
        plan.setTitle(title);
        plan.setScheduledDays(EnumSet.copyOf(List.of(days)));
        return habits.createHabit(username, plan, today).getData().getHabitId();
    }

    private void checkIn(String username, UUID id, LocalDate day) {
        CheckInRequest request = new CheckInRequest();
        request.setHabitId(id);
        habits.checkInToHabit(username, request, day);
    }

    private void join(String username, UUID habit, LocalDate today) {
        events.join(username, HUSS, new ParticipationRequest(List.of(habit), Lane.LEARNING, false), today);
    }

    private static EmailPreferencesDTO choices(Boolean event, Boolean week, Boolean achievements, Boolean squad) {
        return new EmailPreferencesDTO(null, null, null, null, null, event, week, null, achievements, squad, null, null, null, null);
    }

    private void confirm(String username) {
        UserEntity user = users.findByUsername(username);
        user.setEmailVerifiedAt(Instant.now());
        users.save(user);
    }

    private void earned(String username, Achievement achievement, LocalDate day) {
        UserBadge badge = new UserBadge();
        badge.setUser(users.findByUsername(username));
        badge.setAchievement(achievement);
        badge.setEarnedOn(day);
        badges.save(badge);
    }

    /** The website says where someone is with every request, in a header. */
    private void zone(String username, String zone) throws Exception {
        mvc.perform(as(token, get("/api/v1/notifications/preferences"))).andExpect(status().isOk());
        var theirs = notifications.findByUserUsername(username).orElseThrow();
        theirs.setTimezone(zone);
        notifications.save(theirs);
        assertEquals(ZoneId.of(zone), preferences.zoneOf(users.findByUsername(username)));
    }

    private org.springframework.test.web.servlet.ResultActions open(String path, String body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private org.springframework.test.web.servlet.ResultActions login(String username, String password) throws Exception {
        return open("/auth/login", "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}");
    }

    /** What is behind the # of a link. */
    private static String token(Sent email, String page) {
        var found = java.util.regex.Pattern.compile("https://squadup\\.test/" + page + "#([\\w-]+)").matcher(email.get("text"));
        assertTrue(found.find(), email.get("text"));
        return found.group(1);
    }

    /* News from the provider */

    private UUID delivered(String username) throws Exception {
        signUp(username, false);
        send(Instant.now());
        return theirs(username).getFirst().getId();
    }

    private void tell(String type, UUID id, String more) throws Exception {
        String body = news(type, id, more);
        String time = String.valueOf(Instant.now().getEpochSecond());
        String key = "msg_" + UUID.randomUUID();
        mvc.perform(webhook(body, key, time, sign(key, time, body))).andExpect(status().isOk());
    }

    private static String news(String type, UUID id, String more) {
        return "{\"type\":\"" + type + "\",\"data\":{\"email_id\":\"x\",\"tags\":{\"message\":\"" + id + "\"}" + more + "}}";
    }

    private static MockHttpServletRequestBuilder webhook(String body, String id, String time, String signature) {
        return post("/api/v1/email/open/webhook/resend").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("svix-id", id).header("svix-timestamp", time).header("svix-signature", signature);
    }

    private static String sign(String id, String time, String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("secret-for-tests".getBytes(), "HmacSHA256"));
        return "v1," + Base64.getEncoder().encodeToString(mac.doFinal((id + "." + time + "." + body).getBytes()));
    }

    /* Admin */

    /** The account came first and the name on the list later, which is the order docs/EMAIL.md describes. */
    private String boss() throws Exception {
        if (users.findByUsername("boss") == null) {
            String name = "boss" + UUID.randomUUID().toString().substring(0, 6);
            signUp(name, false);
            var user = users.findByUsername(name);
            user.setUsername("boss");
            users.save(user);
        }
        String body = mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"boss\",\"password\":\"pw\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("accessToken").asString();
    }

    private static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON);
    }

    private static String account(String username, String email, String firstName, boolean emailUpdates) {
        return """
                {"username":"%s","password":"pw","email":"%s","dateOfBirth":"2000-01-01","gender":"FEMALE","firstName":"%s","lastName":"B","emailUpdates":%s}
                """.formatted(username, email, firstName, emailUpdates);
    }

    private String signUp(String username, boolean emailUpdates) throws Exception {
        return json.readTree(mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(account(username, username + "@example.com", "Ada", emailUpdates)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("accessToken").asString();
    }
}
