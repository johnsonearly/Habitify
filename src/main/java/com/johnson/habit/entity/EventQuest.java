package com.johnson.habit.entity;

import com.johnson.habit.entity.enums.Quest;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDate;
import java.util.UUID;

/** A quest someone completed in an event, and the XP it brought. Saved, so it stays when habits or dates change. */
@Entity
@Data
@Table(name = "event_quest", uniqueConstraints =
        @UniqueConstraint(name = "uk_event_quest_slot", columnNames = {"participation_id", "quest", "slot"}))
public class EventQuest {
    private static final String ONCE = "once";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "participation_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private EventParticipation participation;

    /** A Quest, kept as plain text: for an enum, Hibernate would fix the list of allowed values in the database. */
    @Column(length = 40, nullable = false)
    private String quest;

    /** The day for a daily quest, "week-2" for a weekly one and "once" for the others, so the database refuses a second reward. */
    @Column(length = 10, nullable = false)
    private String slot;

    /** The user's own date. */
    @Column(name = "earned_on", nullable = false)
    private LocalDate earnedOn;

    private int xp;

    /** {@code week} is the event's own, from 1. */
    public static String slot(Quest quest, LocalDate day, int week) {
        return switch (quest.every()) {
            case DAY -> day.toString();
            case WEEK -> "week-" + week;
            case EVENT -> ONCE;
        };
    }

    public static EventQuest of(EventParticipation participation, Quest quest, String slot, LocalDate day, int xp) {
        EventQuest done = new EventQuest();
        done.participation = participation;
        done.quest = quest.name();
        done.slot = slot;
        done.earnedOn = day;
        done.xp = xp;
        return done;
    }

    public Quest getQuest() {
        return Quest.valueOf(quest);
    }
}
