package com.johnson.habit.service;

import com.johnson.habit.response.exception.ApiException;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class MinimumAgeTest {
    private static int check(String dateOfBirth, String today) {
        return MinimumAge.check(dateOfBirth, LocalDate.parse(today));
    }

    private static void refused(String dateOfBirth, String today) {
        assertThrows(ApiException.class, () -> check(dateOfBirth, today), dateOfBirth);
    }

    @Test
    void countsFromTheEighteenthBirthdayItself() {
        assertEquals(18, check("2008-06-15", "2026-06-15"));
        refused("2008-06-16", "2026-06-15");
        refused("2026-06-15", "2026-06-15");
        refused("2026-06-16", "2026-06-15");
    }

    @Test
    void leapDayBirthdaysCountFromTheFirstOfMarch() {
        refused("2008-02-29", "2026-02-28");
        assertEquals(18, check("2008-02-29", "2026-03-01"));
        assertEquals(20, check("2008-02-29", "2028-02-29"));
        refused("2010-03-01", "2028-02-29");
    }

    @Test
    void refusesDatesThatDoNotExist() {
        for (String bad : new String[]{null, " ", "2001-02-29", "2000-13-01", "01/01/2000"}) refused(bad, "2026-06-15");
    }
}
