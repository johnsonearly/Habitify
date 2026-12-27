package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** Neither person sees the other in a squad, and they are never matched. */
@Entity
@Data
@Table(name = "user_block", uniqueConstraints =
        @UniqueConstraint(name = "uk_user_block", columnNames = {"blocker_id", "blocked_id"}))
public class UserBlock {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "blocker_id", nullable = false)
    private UUID blockerId;

    @Column(name = "blocked_id", nullable = false)
    private UUID blockedId;

    private Instant createdAt = Instant.now();
}
