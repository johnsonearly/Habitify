package com.johnson.habit.entity;

import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.entity.enums.ReminderFrequency;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Which emails someone wants. All of them start off, except news about an event they joined themselves. */
@Entity
@Data
@Table(name = "email_preference")
public class EmailPreference {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private UserEntity user;

    /** In the links of their emails. Whoever has it can change these choices, and nothing else. */
    @Column(nullable = false, unique = true, length = 64)
    @ToString.Exclude
    private String token;

    @Column(name = "event_updates", nullable = false)
    private boolean eventUpdates = true;
    @Column(name = "weekly_summary", nullable = false)
    private boolean weeklySummary;
    /** Their character, their achievements. The history behind every choice is in email_consent. */
    @Column(nullable = false)
    private boolean achievements;
    @Column(nullable = false)
    private boolean squad;

    private boolean reminders;
    @Column(name = "reminder_time", nullable = false)
    private LocalTime reminderTime = LocalTime.of(9, 0);
    /** IANA zone the time above is in. Null until they ask for reminders. */
    private String timezone;
    @Enumerated(EnumType.STRING)
    @Column(name = "reminder_frequency", nullable = false, length = 20)
    private ReminderFrequency reminderFrequency = ReminderFrequency.EVERY_DAY;
    /** Empty means all of them. */
    @ElementCollection
    @CollectionTable(name = "email_reminder_habit", joinColumns = @JoinColumn(name = "preference_id"))
    @Column(name = "habit_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Set<UUID> reminderHabits = new HashSet<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public boolean allows(EmailKind.Group group) {
        return switch (group) {
            case ACCOUNT -> true;
            case REMINDERS -> reminders;
            case EVENT -> eventUpdates;
            case SUMMARY -> weeklySummary;
            case ACHIEVEMENTS -> achievements;
            case SQUAD -> squad;
            case NEWS -> false;
        };
    }

    public void choose(EmailKind.Group group, boolean wanted) {
        switch (group) {
            case REMINDERS -> reminders = wanted;
            case EVENT -> eventUpdates = wanted;
            case SUMMARY -> weeklySummary = wanted;
            case ACHIEVEMENTS -> achievements = wanted;
            case SQUAD -> squad = wanted;
            case ACCOUNT, NEWS -> throw new IllegalArgumentException("Nobody chooses " + group);
        }
    }
}
