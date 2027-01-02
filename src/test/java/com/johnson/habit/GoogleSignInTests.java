package com.johnson.habit;

import com.johnson.habit.repository.UserRepository;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The whole round trip through Spring Security, with a stand-in for Google that signs its own tokens. */
@SpringBootTest
@AutoConfigureMockMvc
class GoogleSignInTests {
    private static RSAKey googleKey;
    private static volatile String idToken;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;

    private String id;

    @DynamicPropertySource
    static void fakeGoogle(DynamicPropertyRegistry registry) throws Exception {
        googleKey = new RSAKeyGenerator(2048).keyID("k").generate();
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            String body = exchange.getRequestURI().getPath().equals("/keys")
                    ? new JWKSet(googleKey.toPublicJWK()).toString()
                    : "{\"access_token\":\"a\",\"token_type\":\"Bearer\",\"expires_in\":60,\"id_token\":\"" + idToken + "\"}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        String url = "http://localhost:" + server.getAddress().getPort();
        String oauth = "spring.security.oauth2.client.";
        registry.add(oauth + "registration.google.client-id", () -> "squadup");
        registry.add(oauth + "registration.google.client-secret", () -> "secret");
        registry.add(oauth + "registration.google.scope", () -> "openid,email");
        registry.add(oauth + "provider.google.token-uri", () -> url + "/token");
        registry.add(oauth + "provider.google.jwk-set-uri", () -> url + "/keys");
        registry.add(oauth + "provider.google.user-info-uri", () -> "");
    }

    @BeforeEach
    void someone() {
        id = UUID.randomUUID().toString();
    }

    private Map<String, Object> person() {
        return new HashMap<>(Map.of("email", id + "@example.com", "email_verified", true, "name", "Ada Stone", "given_name", "Ada"));
    }

    /** Goes to Google and back. Answers where the browser ends up. */
    private MockHttpServletResponse roundTrip(Map<String, Object> claims, RSAKey signedBy, String nonce, Cookie... cookies) throws Exception {
        MvcResult start = mvc.perform(get("/oauth2/authorization/google")).andExpect(status().is3xxRedirection()).andReturn();
        var question = UriComponentsBuilder.fromUriString(start.getResponse().getRedirectedUrl()).build();
        assertEquals("accounts.google.com", question.getHost());
        assertEquals("http://localhost/login/oauth2/code/google", decoded(question.getQueryParams().getFirst("redirect_uri")));
        String state = decoded(question.getQueryParams().getFirst("state"));

        JWTClaimsSet.Builder token = new JWTClaimsSet.Builder().issuer("https://accounts.google.com").subject("g" + id).audience("squadup")
                .issueTime(new Date()).expirationTime(new Date(System.currentTimeMillis() + 60_000))
                .claim("nonce", nonce == null ? decoded(question.getQueryParams().getFirst("nonce")) : nonce);
        claims.forEach(token::claim);
        SignedJWT signed = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k").build(), token.build());
        signed.sign(new RSASSASigner(signedBy));
        idToken = signed.serialize();

        var back = get("/login/oauth2/code/google").param("code", "c").param("state", state)
                .session((MockHttpSession) start.getRequest().getSession());
        if (cookies.length > 0) back.cookie(cookies);
        return mvc.perform(back).andReturn().getResponse();
    }

    private MockHttpServletResponse google(Map<String, Object> claims, Cookie... cookies) throws Exception {
        return roundTrip(claims, googleKey, null, cookies);
    }

    private static String decoded(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static void assertResult(String result, MockHttpServletResponse response) {
        assertEquals("http://localhost:5173/oauth/callback?result=" + result, response.getRedirectedUrl());
    }

    private String accessToken(MockHttpServletResponse response) throws Exception {
        Cookie refresh = response.getCookie("refreshToken");
        assertNotNull(refresh);
        assertTrue(refresh.isHttpOnly() && refresh.getSecure());
        return json.readTree(mvc.perform(get("/auth/refresh").cookie(refresh)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("accessToken").asString();
    }

    private MockHttpServletResponse finishSignUp(MockHttpServletResponse fromGoogle, String dateOfBirth) throws Exception {
        return mvc.perform(post("/auth/google/sign-up").cookie(fromGoogle.getCookie("googleSignUp"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"dateOfBirth\":\"" + dateOfBirth + "\"}")).andReturn().getResponse();
    }

    /** A new person all the way through: Google, then their date of birth. */
    private MockHttpServletResponse newAccount() throws Exception {
        MockHttpServletResponse response = finishSignUp(google(person()), "2000-01-01");
        assertEquals(200, response.getStatus());
        return response;
    }

    private String signUp(String username) throws Exception {
        return json.readTree(mvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"%s","password":"pw","email":"%s","firstName":"Ada","lastName":"Stone","dateOfBirth":"2000-01-01","gender":"FEMALE"}
                """.formatted(username, id.toUpperCase() + "@example.com"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("accessToken").asString();
    }

    private Cookie startConnecting(String token) throws Exception {
        return mvc.perform(post("/api/v1/user/google/connect").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("connectGoogle");
    }

    @Test
    void aNewPersonGetsAnAccountAndComesBackToTheSameOne() throws Exception {
        MockHttpServletResponse fromGoogle = google(person());
        assertResult("new", fromGoogle);
        MockHttpServletResponse first = finishSignUp(fromGoogle, "2000-01-01");
        assertEquals(0, first.getCookie("googleSignUp").getMaxAge());
        mvc.perform(get("/api/v1/user/profile").header("Authorization", "Bearer " + accessToken(first)))
                .andExpect(jsonPath("$.data.name").value("Ada Stone"))
                .andExpect(jsonPath("$.data.googleConnected").value(true));
        long before = users.count();
        Map<String, Object> movedAddress = person();
        movedAddress.put("email", "new-" + id + "@example.com");
        MockHttpServletResponse second = google(movedAddress);
        assertResult("welcome-back", second);
        accessToken(second);
        assertEquals(before, users.count());
        assertFalse(users.findByGoogleId("g" + id).getUsername().contains(id)); // no email in the username
    }

    @Test
    void aNewPersonHasNoAccountUntilTheyConfirmTheyAreAnAdult() throws Exception {
        MockHttpServletResponse fromGoogle = google(person());
        assertNull(fromGoogle.getCookie("refreshToken"));
        assertNull(users.findByGoogleId("g" + id));
        Cookie waiting = fromGoogle.getCookie("googleSignUp");
        assertTrue(waiting.isHttpOnly() && waiting.getSecure());
        // It isn't a way in by itself.
        mvc.perform(get("/api/v1/user/profile").header("Authorization", "Bearer " + waiting.getValue())).andExpect(status().isUnauthorized());

        MockHttpServletResponse tooYoung = finishSignUp(fromGoogle, java.time.LocalDate.now().minusYears(18).plusDays(1).toString());
        assertEquals(400, tooYoung.getStatus());
        assertTrue(tooYoung.getContentAsString().contains("at least 18"));
        assertNull(tooYoung.getCookie("refreshToken"));
        assertNull(users.findByGoogleId("g" + id));

        assertEquals(200, finishSignUp(fromGoogle, java.time.LocalDate.now().minusYears(18).toString()).getStatus());
        assertEquals(18, users.findByGoogleId("g" + id).getAge());
        assertEquals(409, finishSignUp(fromGoogle, "2000-01-01").getStatus()); // only once
    }

    @Test
    void finishingASignUpNeedsGooglesAnswer() throws Exception {
        String body = "{\"dateOfBirth\":\"2000-01-01\"}";
        mvc.perform(post("/auth/google/sign-up").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        mvc.perform(post("/auth/google/sign-up").cookie(new Cookie("googleSignUp", signUp("ada" + id)))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
    }

    @Test
    void nobodyCanUseAPasswordOnAGoogleOnlyAccount() throws Exception {
        newAccount();
        String username = users.findByGoogleId("g" + id).getUsername();
        for (String password : List.of("\"\"", "\"null\"", "\"pw\"")) {
            mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\":\"" + username + "\",\"password\":" + password + "}")).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void aMatchingEmailIsNotEnoughToEnterAnAccountButItsOwnerCanConnect() throws Exception {
        String name = "ada" + id;
        String token = signUp(name);
        MockHttpServletResponse refused = google(person());
        assertResult("email-in-use", refused);
        assertNull(refused.getCookie("refreshToken"));
        assertNull(users.findByGoogleId("g" + id));

        MockHttpServletResponse connected = google(person(), startConnecting(token));
        assertResult("connected", connected);
        assertEquals(0, connected.getCookie("connectGoogle").getMaxAge());
        assertEquals(name, users.findByGoogleId("g" + id).getUsername());
        assertResult("welcome-back", google(person()));
    }

    @Test
    void aGoogleAccountBelongsToOnePerson() throws Exception {
        newAccount();
        String owner = users.findByGoogleId("g" + id).getUsername();
        String other = signUp("other" + id);
        assertResult("google-in-use", google(person(), startConnecting(other)));
        assertEquals(owner, users.findByGoogleId("g" + id).getUsername());
    }

    @Test
    void connectingNeedsASignedInUserAndARealConnectCookie() throws Exception {
        mvc.perform(post("/api/v1/user/google/connect")).andExpect(status().isUnauthorized());
        String token = signUp("ada" + id);
        assertResult("failed", google(person(), new Cookie("connectGoogle", token))); // some other token of ours
        assertNull(users.findByGoogleId("g" + id));
    }

    @Test
    void answersThatAreNotFromGoogleAreRefused() throws Exception {
        RSAKey someoneElse = new RSAKeyGenerator(2048).keyID("k").generate();
        assertResult("failed", roundTrip(person(), someoneElse, null));
        assertResult("failed", roundTrip(person(), googleKey, "another-nonce"));
        Map<String, Object> otherApp = person();
        otherApp.put("aud", "another-app");
        assertResult("failed", google(otherApp));
        Map<String, Object> unverified = person();
        unverified.put("email_verified", false);
        assertResult("failed", google(unverified));
        assertResult("failed", mvc.perform(get("/login/oauth2/code/google").param("code", "c").param("state", "made-up"))
                .andReturn().getResponse());
        assertNull(users.findByGoogleId("g" + id));
    }

    @Test
    void changingYourMindAtGoogleIsNotAnError() throws Exception {
        MvcResult start = mvc.perform(get("/oauth2/authorization/google")).andReturn();
        String state = decoded(UriComponentsBuilder.fromUriString(start.getResponse().getRedirectedUrl()).build().getQueryParams().getFirst("state"));
        assertResult("cancelled", mvc.perform(get("/login/oauth2/code/google").param("error", "access_denied").param("state", state)
                .session((MockHttpSession) start.getRequest().getSession())).andReturn().getResponse());
    }

    @Test
    void theRestOfTheApiStillNeedsAToken() throws Exception {
        mvc.perform(get("/auth/providers")).andExpect(jsonPath("$.data.google").value(true));
        mvc.perform(get("/api/v1/user/profile")).andExpect(status().isUnauthorized());
        mvc.perform(get("/login")).andExpect(status().isUnauthorized());
    }
}
