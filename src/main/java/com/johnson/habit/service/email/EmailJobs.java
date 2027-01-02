package com.johnson.habit.service.email;

import com.johnson.habit.repository.EmailPreferenceRepository;
import com.johnson.habit.repository.EventParticipationRepository;
import com.johnson.habit.service.LiveEvents;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.UUID;
import java.util.function.Consumer;

/** Everything about emails that happens by the clock. All of it runs on the server, and none of it while emails are off. */
@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "email.scheduler.enabled", matchIfMissing = true)
public class EmailJobs {
    private final EmailSettings settings;
    private final EmailDispatcher dispatcher;
    private final EmailPlanner planner;
    private final EmailCleaner cleaner;
    private final EmailPreferenceRepository preferences;
    private final EventParticipationRepository participations;
    private final LiveEvents events;

    @Scheduled(fixedDelay = 10_000, initialDelay = 10_000)
    public void send() {
        dispatcher.sendDue(Instant.now());
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 20_000)
    public void remind() {
        if (!settings.isReady()) return;
        Instant now = Instant.now();
        forEach("plan a reminder", preferences.findUsersWithReminders(), id -> planner.remind(id, now));
    }

    @Scheduled(fixedDelay = 600_000, initialDelay = 30_000)
    public void daily() {
        if (!settings.isReady()) return;
        Instant now = Instant.now();
        LocalDate today = now.atZone(ZoneOffset.UTC).toLocalDate();
        events.getList().forEach((id, event) -> {
            // A day of room on each side for the time zones.
            if (today.isBefore(event.getStartsOn().minusDays(2)) || today.isAfter(event.endsOn().plusDays(3))) return;
            forEach("plan an event email", participations.findPeopleIn(id), user -> planner.event(user, id, now));
        });
        // After the events, because nobody gets two of these on one day.
        forEach("plan a weekly or achievement email", preferences.findUsersWithDailyKinds(), user -> planner.daily(user, now));
    }

    /** What has served its purpose isn't kept. */
    @Scheduled(fixedDelay = 6 * 3_600_000, initialDelay = 120_000)
    public void tidy() {
        cleaner.tidy(Instant.now());
    }

    /** One person's bad data must not stop everyone else's emails. */
    private static void forEach(String what, Collection<UUID> ids, Consumer<UUID> work) {
        for (UUID id : ids) {
            try {
                work.accept(id);
            } catch (RuntimeException e) {
                log.error("Couldn't {} for {}", what, id, e);
            }
        }
    }
}
