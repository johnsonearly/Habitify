package com.johnson.habit.service;

import com.johnson.habit.repository.UserBadgeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/** Gives people who were here before achievements the ones they already earned. Later starts find nobody left. */
@Component
@RequiredArgsConstructor
@Slf4j
public class AchievementCatchUp {
    private final UserBadgeRepository badges;
    private final RewardService rewards;

    @EventListener(ApplicationReadyEvent.class)
    public void run() {
        for (String username : badges.findUsernamesWithProgressButNoBadge()) {
            try {
                rewards.catchUp(username, LocalDate.now());
            } catch (RuntimeException e) {
                // Their next check-in saves them instead.
                log.warn("Couldn't work out earlier achievements for one account: {}", e.getClass().getSimpleName());
            }
        }
    }
}
