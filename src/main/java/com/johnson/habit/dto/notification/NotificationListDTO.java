package com.johnson.habit.dto.notification;

import com.johnson.habit.entity.enums.NotificationType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record NotificationListDTO(long unread, List<Item> items) {
    public record Item(UUID id, NotificationType type, String title, String body, String link, Instant createdAt, boolean read) {
    }
}
