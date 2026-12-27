package com.johnson.habit.auth.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;

/** Turns on Google sign-in when both values are given. Spring's own settings refuse to start with empty ones. */
@Configuration
@ConditionalOnExpression("!'${google.client-id:}'.isBlank() && !'${google.client-secret:}'.isBlank()")
public class GoogleConfig {
    @Bean
    public ClientRegistrationRepository clientRegistrationRepository(@Value("${google.client-id}") String id,
                                                                     @Value("${google.client-secret}") String secret,
                                                                     @Value("${app.api-url:}") String apiUrl) {
        // Google must send people back to the site they left from, or the cookie from the start is missing.
        String api = apiUrl.isBlank() ? "{baseUrl}" : apiUrl.trim().replaceAll("/+$", "");
        return new InMemoryClientRegistrationRepository(CommonOAuth2Provider.GOOGLE.getBuilder("google")
                .clientId(id.trim()).clientSecret(secret.trim())
                .redirectUri(api + "/login/oauth2/code/{registrationId}").build());
    }
}
