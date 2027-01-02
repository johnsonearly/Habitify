package com.johnson.habit.service;

import com.johnson.habit.response.exception.ApiException;

import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeParseException;

/** Every new account has to pass this, however it is created. */
public final class MinimumAge {
    public static final int YEARS = 18;

    private MinimumAge() {
    }

    /**
     * The person's age, or a refusal that says what is wrong. Someone born on 29 February turns 18 on 1 March
     * in years without that day.
     */
    public static int check(String dateOfBirth, LocalDate today) {
        if (dateOfBirth == null || dateOfBirth.isBlank()) throw ApiException.badRequest("Enter your date of birth.");
        LocalDate born;
        try {
            born = LocalDate.parse(dateOfBirth.trim());
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest("That date of birth doesn't exist. Check it and try again.");
        }
        if (born.isAfter(today)) throw ApiException.badRequest("Your date of birth can't be in the future.");
        int age = Period.between(born, today).getYears();
        if (age < YEARS) throw ApiException.badRequest("You need to be at least " + YEARS + " to join SquadUp.");
        return age;
    }
}
