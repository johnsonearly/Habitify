package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A weekly challenge someone finished. Until then there is nothing to store: what the challenge is, and how far along
 * they are, follows from their plan and check-ins (service/WeeklyChallenge).
 */
@Entity
@Data
@Table(name = "completed_challenge", uniqueConstraints =
        @UniqueConstraint(name = "uk_completed_challenge_user_week", columnNames = {"user_id", "week_start"}))
public class CompletedChallenge {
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

    /** What it asked for when it was finished, so changing the plan afterwards doesn't move it. */
    private int target;

    @Column(name = "completed_on", nullable = false)
    private LocalDate completedOn;
}
