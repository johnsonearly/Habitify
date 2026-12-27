package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.util.UUID;

/** A break. Days from {@code pausedFrom} up to, not including, {@code resumedOn} aren't planned at all. */
@Entity
@Data
@Table(name = "habit_pause")
public class HabitPause {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "habit_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Habit habit;

    @Column(nullable = false)
    private LocalDate pausedFrom;

    /** Null while the break is still going. */
    private LocalDate resumedOn;

    public boolean covers(LocalDate date) {
        return !date.isBefore(pausedFrom) && (resumedOn == null || date.isBefore(resumedOn));
    }
}
