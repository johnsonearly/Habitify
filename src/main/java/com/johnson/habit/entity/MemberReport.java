package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.*;
import com.johnson.habit.entity.enums.ReportReason;

import java.time.Instant;
import java.util.UUID;

/** A report about another member, kept for someone running SquadUp to review. */
@Entity
@Data
@Table(name = "member_report")
public class MemberReport {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID reporterId;

    @Column(nullable = false)
    private UUID reportedId;

    @Column(nullable = false)
    private UUID groupId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReportReason reason;

    private Instant createdAt = Instant.now();
}
