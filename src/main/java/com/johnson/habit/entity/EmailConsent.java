package com.johnson.habit.entity;

import com.johnson.habit.entity.enums.ConsentSource;
import com.johnson.habit.entity.enums.EmailKind;
import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;
import java.util.UUID;

/** Proof of who agreed to which emails, when, where and to what, and of when they stopped. Rows are never removed. */
@Entity
@Data
@Table(name = "email_consent", indexes = @Index(name = "ix_email_consent_user", columnList = "user_id, created_at"))
public class EmailConsent {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "user_id", nullable = false)
    private UUID userId;
    @Column(nullable = false)
    private String email;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EmailKind.Group type;
    /** False for a withdrawal, which has a row of its own. */
    private boolean given;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ConsentSource source;
    /** What they agreed to, word for word. Null when it was withdrawn. */
    @Column(length = 400)
    private String wording;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    /** On what they agreed to: when they stopped it again. */
    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;
}
