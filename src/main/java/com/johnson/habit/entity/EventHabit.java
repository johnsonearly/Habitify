package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDate;
import java.util.UUID;

/** A habit someone plays an event with. It doesn't point at the habit itself, because this has to outlive it. */
@Entity
@Data
@Table(name = "event_habit", uniqueConstraints =
        @UniqueConstraint(name = "uk_event_habit", columnNames = {"participation_id", "habit_id"}))
public class EventHabit {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "participation_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private EventParticipation participation;

    @Column(name = "habit_id", nullable = false)
    private UUID habitId;

    /** Sessions count from this day on. */
    @Column(name = "added_on", nullable = false)
    private LocalDate addedOn;

    // Filled in when the habit is deleted, because its records go with it. Deleting one doesn't change a score.
    private Integer keptDone;
    private Integer keptCounted;
}
