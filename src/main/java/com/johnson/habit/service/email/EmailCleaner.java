package com.johnson.habit.service.email;

import com.johnson.habit.repository.AccountLinkRepository;
import com.johnson.habit.repository.EmailMessageRepository;
import com.johnson.habit.repository.EmailWebhookEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

@Component
@RequiredArgsConstructor
public class EmailCleaner {
    /** Longer than the provider keeps repeating a report. */
    private static final Duration KEEP_REPORTS = Duration.ofDays(90);
    private static final Duration KEEP_LINKS = Duration.ofDays(7);

    private final EmailMessageRepository messages;
    private final EmailWebhookEventRepository reports;
    private final AccountLinkRepository links;

    @Transactional
    public void tidy(Instant now) {
        messages.emptyExpired(now);
        reports.deleteOlderThan(now.minus(KEEP_REPORTS));
        links.deleteExpired(now.minus(KEEP_LINKS));
    }
}
