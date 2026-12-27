package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.*;
import com.johnson.habit.entity.enums.SquadFeeling;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** What the user took from a week. Private to them. */
@Entity
@Data
@Table(name = "weekly_reflection", uniqueConstraints =
        @UniqueConstraint(name = "uk_reflection_user_week", columnNames = {"user_id", "week_start"}))
public class WeeklyReflection {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private UserEntity user;

    @Column(name = "week_start", nullable = false)
    private LocalDate weekStart;

    @Column(length = 160)
    private String focus;       // for the week after

    @Enumerated(EnumType.STRING)
    private SquadFeeling squadFeeling;

    private Instant completedAt;
}
