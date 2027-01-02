package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;
import java.util.UUID;

/** One report from the provider. Its id is the provider's own, so a repeated report is recognised. */
@Entity
@Data
@Table(name = "email_webhook_event", indexes = @Index(name = "ix_email_webhook_event_received", columnList = "received_at"))
public class EmailWebhookEvent {
    public enum Outcome {
        DONE,
        /** Not about an email of ours, or of a type we don't use. */
        IGNORED,
        /** Something went wrong here. The provider sends it again. */
        FAILED
    }

    @Id
    @Column(length = 100)
    private String id;
    @Column(nullable = false, length = 60)
    private String type;
    @Column(name = "message_id")
    private UUID messageId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Outcome outcome;
    /** Without anything personal. */
    @Column(length = 300)
    private String problem;
    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;
}
