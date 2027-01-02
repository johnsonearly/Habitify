package com.johnson.habit.auth.util;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class CookieUtil {
    public static final String REFRESH_COOKIE = "refreshToken";
    public static final String CONNECT_COOKIE = "connectGoogle";
    public static final String SIGN_UP_COOKIE = "googleSignUp";
    static final long SIGN_UP_SECONDS = 900;

    public static ResponseCookie createConnectCookie(String token) {
        return shortCookie(CONNECT_COOKIE, token, 300);
    }

    public static ResponseCookie clearConnectCookie() {
        return shortCookie(CONNECT_COOKIE, "", 0);
    }

    public static ResponseCookie createSignUpCookie(String token) {
        return shortCookie(SIGN_UP_COOKIE, token, SIGN_UP_SECONDS);
    }

    public static ResponseCookie clearSignUpCookie() {
        return shortCookie(SIGN_UP_COOKIE, "", 0);
    }

    private static ResponseCookie shortCookie(String name, String value, long seconds) {
        return ResponseCookie.from(name, value)
                .httpOnly(true).secure(true).path("/").maxAge(seconds).sameSite("None").build();
    }

    public static ResponseCookie createRefreshTokenCookie(String refreshToken) {
        return ResponseCookie.from(REFRESH_COOKIE, refreshToken)
                .httpOnly(true)                // Stops JavaScript from reading the cookie (Crucial XSS defense)
                .secure(true)                  // Forces transmission only over HTTPS connections
                .path("/")                     // Makes the cookie accessible across your entire API route
                .maxAge(604800)                // 7 days in seconds, same as the refresh token
                .sameSite("None")            // Guards against CSRF attacks
                // .domain("yourdomain.com")   // Uncomment and change for production cross-domain sharing
                .build();
    }
    public static ResponseCookie createCleanCookie() {
        return ResponseCookie.from(REFRESH_COOKIE, "")
                .httpOnly(true)
                .secure(true)
                .path("/")
                .maxAge(0)
                .sameSite("None")              // Same as when it was set, or a browser may refuse to clear it
                .build();
    }
    public static ResponseCookie createCleanCookie(String token, long durationInSeconds) {
        return ResponseCookie.from("token", token)
                .httpOnly(true)
                .secure(true)
                .path("/")
                .maxAge(durationInSeconds)
                .sameSite("Strict")
                .build();
    }




}

