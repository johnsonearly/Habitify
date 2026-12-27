package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.*;
import com.johnson.habit.entity.enums.Cheer;

import java.time.Instant;
import java.util.UUID;

/** One member's reaction to a session another member chose to share. */
@Entity
@Data
@Table(name = "encouragement", uniqueConstraints =
        @UniqueConstraint(name = "uk_encouragement_sender_check_in", columnNames = {"sender_id", "check_in_id"}))
public class Encouragement {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "sender_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private UserEntity sender;

    @ManyToOne
    @JoinColumn(name = "check_in_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private CheckIn checkIn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Cheer cheer;

    private Instant createdAt = Instant.now();
}
