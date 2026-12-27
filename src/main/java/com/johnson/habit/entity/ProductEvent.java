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

    /** Text without a fixed list, so adding an event never needs a migration. */
    @Convert(converter = EventTypeConverter.class)
    @Column(nullable = false, length = 40)
    private EventType type;

    /** The habit or squad it was about, if any. */
    private UUID subjectId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Converter
    public static class EventTypeConverter implements AttributeConverter<EventType, String> {
        @Override
        public String convertToDatabaseColumn(EventType type) {
            return type == null ? null : type.name();
        }

        @Override
        public EventType convertToEntityAttribute(String value) {
            return value == null ? null : EventType.valueOf(value);
        }
    }
}
