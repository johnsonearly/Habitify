package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;

/** An address nothing is sent to any more: it doesn't exist, its owner reported us, or it isn't the account owner's. */
@Entity
@Data
@Table(name = "email_suppression")
public class EmailSuppression {
    public enum Reason { BOUNCED, COMPLAINED, NOT_THEIRS }

    /** In lower case. */
    @Id
    private String email;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Reason reason;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
