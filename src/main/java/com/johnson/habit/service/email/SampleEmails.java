package com.johnson.habit.service.email;

import com.johnson.habit.entity.enums.Achievement;
import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.entity.enums.EventAchievement;
import com.johnson.habit.entity.enums.Lane;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.LiveEvents;
import com.johnson.habit.service.email.AutomaticEmails.Week;
import com.johnson.habit.service.email.EmailService.Draft;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Every email once with made-up numbers, for an admin's test. Nobody's own records are in here. */
@Component
@RequiredArgsConstructor
class SampleEmails {
    private static final String KEY = "sample";

    private final AutomaticEmails texts;
    private final EmailLinks links;
    private final LiveEvents events;

    Draft of(EmailKind kind) {
        UUID nobody = new UUID(0, 0);
        return switch (kind) {
            case WELCOME -> texts.welcome(nobody, links.to("/confirm-email#sample"));
            case EMAIL_CONFIRMATION -> texts.confirmation(links.to("/confirm-email#sample"));
            case PASSWORD_RESET -> texts.passwordReset("sample", links.to("/reset-password#sample"));
            case SECURITY_NOTICE -> texts.changed(AccountChanged.What.PASSWORD_CHANGED);
            case HABIT_REMINDER -> texts.reminder(KEY, 0, List.of("Read (small version: one page)", "Go for a walk"));
            case WEEKLY_PROGRESS -> texts.weeklyProgress(KEY, 5, 7, 4, 7);
            case ACHIEVEMENT -> texts.achievements(KEY, List.of(Achievement.FINDING_YOUR_RHYTHM));
            case SQUAD_GOAL -> texts.squadGoal(KEY, "Early birds", 12);
            case TEST, NEWSLETTER -> throw ApiException.badRequest("There's nothing to show for that one");
            default -> ofEvent(kind, nobody);
        };
    }

    private Draft ofEvent(EmailKind kind, UUID nobody) {
        Map.Entry<String, LiveEvents.Definition> first = events.getList().entrySet().stream().findFirst()
                .orElseThrow(() -> ApiException.conflict("There is no event to show this for"));
        String id = first.getKey();
        LiveEvents.Definition event = first.getValue();
        return switch (kind) {
            case EVENT_JOINED -> texts.joined(nobody, id, event, Lane.LEARNING, 20, event.getStartsOn().minusDays(1));
            case EVENT_STARTING_SOON -> texts.startingSoon(KEY, id, event);
            case EVENT_STARTED -> texts.started(KEY, id, event);
            case EVENT_MILESTONE -> texts.halfway(KEY, id, 10, 20);
            case AVATAR_REWARD -> texts.evolved(KEY, id, 3, 6);
            case EVENT_FINISH_NEAR -> texts.almostThere(KEY, id, event, 2);
            case WEEKLY_SUMMARY -> texts.weekly(KEY, id, event, Lane.LEARNING,
                    new Week(1, 2, 5, 5, 7, 71, 8, 3, 2, 5, 20, List.of(EventAchievement.FIRST_QUEST.getTitle(), EventAchievement.FIRST_FIVE.getTitle())));
            case EVENT_RESULTS -> texts.results(KEY, id, event, 20, 5, Lane.LEARNING, 3, true, List.of(EventAchievement.FINISHER.getTitle()));
            default -> throw new IllegalArgumentException(kind + " isn't about an event");
        };
    }
}
