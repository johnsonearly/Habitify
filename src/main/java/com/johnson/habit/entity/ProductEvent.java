package com.johnson.habit.entity;

import jakarta.persistence.*;
import lombok.*;
import com.johnson.habit.entity.enums.EventType;

import java.time.Instant;
import java.util.UUID;

@Entity
@Data
@Table(name = "product_event", indexes = {
        @Index(name = "ix_product_event_type", columnList = "type, created_at"),
        @Index(name = "ix_product_event_user", columnList = "user_id, created_at")})
public class ProductEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /** An EventType, kept as plain text: for an enum, Hibernate would fix the list of allowed values in the database. */
    @Column(nullable = false, length = 40)
    private String type;

    /** The habit or squad it was about, if any. */
    private UUID subjectId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public EventType getType() {
        return EventType.valueOf(type);
    }

    public void setType(EventType type) {
        this.type = type.name();
    }
}
