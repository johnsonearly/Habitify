package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** One browser that agreed to receive notifications. */
@Entity
@Data
@Table(name = "push_subscription")
public class PushSubscription {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private UserEntity user;

    /** Anyone holding this address could try to message the browser, so it never leaves the backend. */
    @Column(nullable = false, unique = true, length = 1000)
    @ToString.Exclude
    private String endpoint;

    @Column(nullable = false, length = 200)
    @ToString.Exclude
    private String p256dh;

    @Column(nullable = false, length = 100)
    @ToString.Exclude
    private String auth;

    private Instant createdAt = Instant.now();
}
