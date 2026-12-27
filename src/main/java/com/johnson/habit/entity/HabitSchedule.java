package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * Which weekdays a habit is planned for, from a given date on.
 * Changing the days adds a row instead of overwriting, so past progress keeps being
 * measured against the plan that applied at the time. No rows means every day.
 */
@Entity
@Data
@Table(name = "habit_schedule")
public class HabitSchedule {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "habit_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Habit habit;

    @Column(nullable = false)
    private LocalDate effectiveFrom;

    @Convert(converter = DaysOfWeekConverter.class)
    @Column(name = "days", nullable = false)
    private Set<DayOfWeek> days;
}
