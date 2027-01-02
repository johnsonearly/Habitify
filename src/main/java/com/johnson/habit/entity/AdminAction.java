package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;
import java.util.UUID;

/** What an admin did, for looking back. Rows are only ever added, and never hold recipients. */
@Entity
@Data
@Table(name = "admin_action", indexes = @Index(name = "ix_admin_action_created", columnList = "created_at"))
public class AdminAction {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private String admin;
    @Column(nullable = false, length = 40)
    private String action;
    @Column(name = "subject_id")
    private UUID subjectId;
    @Column(length = 300)
    private String detail;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
