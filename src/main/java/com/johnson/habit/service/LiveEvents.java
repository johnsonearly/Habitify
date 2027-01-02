package com.johnson.habit.service;

import com.johnson.habit.entity.enums.Quest;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The events people can take part in, such as HUSS MODE. Each is a few lines in application.properties
 * (live-events.list.*), so the next one needs no new code here. How one looks and sounds is up to the website.
 */
@Component
@Data
@ConfigurationProperties(prefix = "live-events")
public class LiveEvents {
    /** An event shows all of its days, so it has to stay short enough for that. */
    static final int MAX_DAYS = 62;
    /** Showing up once isn't a challenge, so nobody joins with fewer days than this to go. */
    static final int MIN_DAYS = 2;

    /** How long an event that is over is still shown to people who weren't in it. */
    static final int DAYS_SHOWN_AFTERWARDS = 7;

    /** REGISTRATION: people can join, and it hasn't started. EXPIRED: over, and only still there for who took part. */
    public enum Status { UPCOMING, REGISTRATION, ACTIVE, ENDED, EXPIRED }

    /** By id, in the order they are listed. */
    private Map<String, Definition> list = new LinkedHashMap<>();

    @Data
    public static class Definition {
        private String name;
        private String description;
        /** Which of the website's looks it has. Several events can share one. */
        private String theme;
        /** What the badge was for. */
        private String condition;
        private LocalDate startsOn;
        /** Raising this extends an event that is already going. */
        private int days;
        /** People can join from this many days before it starts. */
        private int registrationDays;
        /** And as long as it goes on for at least this many days, so that there is something left to do. */
        private int joinDaysLeft = MIN_DAYS;
        /** What is offered, and the XP each is worth. SHOW_UP is always part of it: the days are counted from it. */
        private Map<Quest, Integer> quests = new EnumMap<>(Quest.class);

        public LocalDate endsOn() {
            return startsOn.plusDays(days - 1L);
        }

        public LocalDate lastJoinDay() {
            return startsOn.plusDays(days - (long) joinDaysLeft);
        }

        /** By the user's own date, so it starts and ends at their midnight. */
        public Status status(LocalDate today) {
            if (today.isBefore(startsOn.minusDays(registrationDays))) return Status.UPCOMING;
            if (today.isBefore(startsOn)) return Status.REGISTRATION;
            if (!today.isAfter(endsOn())) return Status.ACTIVE;
            return today.isAfter(endsOn().plusDays(DAYS_SHOWN_AFTERWARDS)) ? Status.EXPIRED : Status.ENDED;
        }

        public boolean isOver(LocalDate today) {
            return today.isAfter(endsOn());
        }

        /** The event's own week a day is in, from 1. */
        public int week(LocalDate date) {
            return (int) ChronoUnit.DAYS.between(startsOn, date) / 7 + 1;
        }

        /** Only whole ones have a weekly quest. */
        public int wholeWeeks() {
            return days / 7;
        }

        private boolean isComplete() {
            return name != null && description != null && theme != null && condition != null && startsOn != null
                    && days >= MIN_DAYS && days <= MAX_DAYS && registrationDays >= 0
                    && joinDaysLeft >= MIN_DAYS && joinDaysLeft <= days && quests.containsKey(Quest.SHOW_UP)
                    && quests.values().stream().allMatch(xp -> xp != null && xp >= 0);
        }
    }

    @PostConstruct
    void check() {
        list.forEach((id, event) -> {
            if (!id.matches("[a-z0-9-]{1,40}") || !event.isComplete()) {
                throw new IllegalStateException("live-events.list." + id + " is incomplete in application.properties");
            }
        });
    }

    public Optional<Definition> find(String id) {
        return Optional.ofNullable(list.get(id));
    }
}
