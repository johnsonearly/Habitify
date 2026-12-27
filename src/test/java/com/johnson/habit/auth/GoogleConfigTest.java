package com.johnson.habit.auth;

import com.johnson.habit.auth.config.GoogleConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GoogleConfigTest {
    @Test
    void googleSendsPeopleBackToTheAddressBrowsersUse() {
        assertEquals("{baseUrl}/login/oauth2/code/{registrationId}", redirectUri(""));
        assertEquals("https://site.example/login/oauth2/code/{registrationId}", redirectUri("https://site.example/ "));
    }

    private static String redirectUri(String apiUrl) {
        return new GoogleConfig().clientRegistrationRepository("id", "secret", apiUrl).findByRegistrationId("google").getRedirectUri();
    }
}
