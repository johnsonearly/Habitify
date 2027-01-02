package com.johnson.habit.service.email;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Says at the start what the environment allows. Something missing stops emails, never the server. */
@Component
@RequiredArgsConstructor
@Slf4j
public class EmailStartup implements ApplicationRunner {
    private final EmailSettings settings;

    @Override
    public void run(ApplicationArguments args) {
        if (!settings.isReady()) {
            log.warn("No emails are sent until these are set: {}. See docs/EMAIL.md", settings.missing());
            return;
        }
        log.info("Emails go out through {} from {}", settings.getProvider(), settings.getFromAddress().trim());
        if (!settings.hasWebhook()) log.warn("EMAIL_WEBHOOK_SECRET isn't set or isn't a signing secret, so bounces and complaints go unnoticed");
        if (!settings.canSendCommercial()) log.warn("EMAIL_MAILING_ADDRESS isn't set, so emails about achievements and squads are held back");
    }
}
