package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.*;
import com.johnson.habit.entity.enums.NotificationType;
import com.johnson.habit.entity.enums.PushState;

import java.time.Instant;
import java.util.UUID;

@Entity
@Data
@Table(name = "notification",
        uniqueConstraints = @UniqueConstraint(name = "uk_notification_user_key", columnNames = {"user_id", "dedupe_key"}),
        indexes = {
                @Index(name = "ix_notification_user", columnList = "user_id, created_at"),
                @Index(name = "ix_notification_push", columnList = "push_state")})
public class Notification {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private UserEntity user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationType type;

    /** Names the thing this is about, e.g. one habit on one day. The database allows it once per user. */
    @Column(name = "dedupe_key", nullable = false, length = 160)
    private String dedupeKey;

    @Column(nullable = false, length = 200)
    private String title;
    @Column(length = 400)
    private String body;
    /** Path inside the app. */
    @Column(nullable = false)
    private String link;

    /** The habit it is about, so deleting the habit removes it too. */
    private UUID habitId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    private Instant readAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "push_state", nullable = false)
    private PushState pushState = PushState.NONE;
    private int pushAttempts;
    private Instant pushedAt;
}
