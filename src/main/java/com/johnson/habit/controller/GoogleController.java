package com.johnson.habit.controller;

import com.johnson.habit.auth.util.CookieUtil;
import com.johnson.habit.auth.util.JwtUtil;
import com.johnson.habit.response.SuccessResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Google sign-in itself starts at /oauth2/authorization/google, which Spring Security provides. */
@RestController
@RequiredArgsConstructor
public class GoogleController {
    private final ObjectProvider<ClientRegistrationRepository> registrations;

    /** Which sign-in buttons to show. */
    @GetMapping("/auth/providers")
    public SuccessResponse<Map<String, Boolean>> providers() {
        return SuccessResponse.ok("Providers found", Map.of("google", registrations.getIfAvailable() != null));
    }

    /**
     * Call this right before sending a signed-in user to Google. The cookie lasts five minutes and makes the
     * answer connect to this account. Only this authenticated call can set it, so another site can't start it.
     */
    @PostMapping("/api/v1/user/google/connect")
    public ResponseEntity<SuccessResponse<Void>> connect(Authentication auth) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, CookieUtil.createConnectCookie(JwtUtil.generateConnectToken(auth.getName())).toString())
                .body(SuccessResponse.ok("Continue with Google", null));
    }
}
