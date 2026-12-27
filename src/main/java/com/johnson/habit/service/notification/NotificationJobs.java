package com.johnson.habit.service.notification;

import com.johnson.habit.repository.NotificationPreferenceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "notifications.scheduler.enabled", matchIfMissing = true)
public class NotificationJobs {
    private final NotificationPreferenceRepository preferences;
    private final ReminderPlanner planner;
    private final PushDispatcher dispatcher;

    @Scheduled(fixedDelay = 60_000, initialDelay = 10_000)
    public void everyMinute() {
        Instant now = Instant.now();
        for (UUID id : preferences.findIdsWithScheduledTypes()) {
            try {
                planner.run(id, now);
            } catch (Exception e) {
                // One person's bad data must not stop everyone else's reminders.
                log.error("Couldn't work out reminders for preference {}", id, e);
            }
        }
        dispatcher.sendPending(Instant.now());
    }
}
