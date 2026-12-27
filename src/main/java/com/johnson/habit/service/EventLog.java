package com.johnson.habit.service;

import com.johnson.habit.entity.ProductEvent;
import com.johnson.habit.entity.enums.EventType;
import com.johnson.habit.repository.ProductEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Records what happened, for the measures in docs/METRICS.md. Ids and event names only. */
@Service
@RequiredArgsConstructor
public class EventLog {
    private final ProductEventRepository events;

    public void record(UUID userId, EventType type, UUID subjectId) {
        ProductEvent event = new ProductEvent();
        event.setUserId(userId);
        event.setType(type);
        event.setSubjectId(subjectId);
        events.save(event);
    }
}
