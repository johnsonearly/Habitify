package com.johnson.habit.auth.util;

import jakarta.servlet.http.HttpServletRequest;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * "Today" for the person making the request. The client sends its IANA zone in X-Timezone; the date itself
 * still comes from the server clock. Without a usable header we fall back to the server's zone.
 */
public final class ClientDate {
    public static final String TIMEZONE_HEADER = "X-Timezone";

    private ClientDate() {
    }

    public static LocalDate today(HttpServletRequest request) {
        return LocalDate.now(zone(request));
    }

    /** The user's zone, or the server's without a usable header. */
    public static ZoneId zone(HttpServletRequest request) {
        String zone = request.getHeader(TIMEZONE_HEADER);
        if (zone != null && !zone.isBlank()) {
            try {
                return ZoneId.of(zone.trim());
            } catch (DateTimeException ignored) {
                // unknown zone: use the server's
            }
        }
        return ZoneId.systemDefault();
    }
}
