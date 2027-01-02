package com.johnson.habit.entity;

import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.entity.enums.EmailState;
import jakarta.persistence.*;
import lombok.Data;
import lombok.ToString;

import java.time.Instant;
import java.util.UUID;

/**
 * One email to one person: first in the queue, later the record of what became of it. The key names what it is about, and
 * the database allows it once, so running anything twice can't send it twice.
 */
@Entity
@Data
@Table(name = "email_message",
        uniqueConstraints = @UniqueConstraint(name = "uk_email_message_key", columnNames = "dedupe_key"),
        indexes = {
                @Index(name = "ix_email_message_due", columnList = "state, next_attempt_at"),
                @Index(name = "ix_email_message_created", columnList = "created_at"),
                @Index(name = "ix_email_message_user", columnList = "user_id, kind, created_at")})
public class EmailMessage {
    /** Also the idempotency key at the provider. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "user_id", nullable = false)
    private UUID userId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EmailKind kind;
    @Column(name = "dedupe_key", nullable = false, length = 160)
    private String dedupeKey;
    @Column(name = "to_address", nullable = false)
    @ToString.Exclude
    private String toAddress;
    @Column(nullable = false, length = 200)
    private String subject;
    /** Emptied once it has been sent, or when nobody could still try again. */
    @Column(columnDefinition = "text")
    @ToString.Exclude
    private String html;
    @Column(name = "plain_text", columnDefinition = "text")
    @ToString.Exclude
    private String plainText;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EmailState state = EmailState.QUEUED;
    /** Times it went wrong in a way worth another try. */
    private int attempts;
    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;
    /** From then on it would only be noise. */
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "claimed_at")
    private Instant claimedAt;
    /** The provider recognises a repeat for 24 hours from here. */
    @Column(name = "first_tried_at")
    private Instant firstTriedAt;
    /** Why it isn't there yet, without anything personal. */
    @Column(length = 300)
    private String problem;
    @Column(name = "provider_id", length = 100)
    private String providerId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "accepted_at")
    private Instant acceptedAt;
    /** The reader's mail server asked to wait. The provider keeps trying. */
    @Column(name = "delayed_at")
    private Instant delayedAt;
    @Column(name = "delivered_at")
    private Instant deliveredAt;
    @Column(name = "bounced_at")
    private Instant bouncedAt;
    @Column(name = "complained_at")
    private Instant complainedAt;
    @Column(name = "clicked_at")
    private Instant clickedAt;
    /** They stopped this kind of email from this one. */
    @Column(name = "unsubscribed_at")
    private Instant unsubscribedAt;
}
