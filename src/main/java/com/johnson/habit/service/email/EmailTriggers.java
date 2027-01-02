package com.johnson.habit.service.email;

import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

/**
 * Listens for what emails follow from. It runs once the change itself is safely saved, and whatever goes wrong here stays
 * here: nobody's sign-up fails because of an email.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EmailTriggers {
    private final EmailPlanner planner;
    private final EmailPreferences preferences;
    private final UserRepository users;
    private final PlatformTransactionManager transactions;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void accountCreated(AccountCreated account) {
        // What they agreed to is saved on its own, so that it doesn't depend on the welcome.
        if (account.emailUpdates()) {
            safely("a consent", () -> {
                UserEntity user = users.findById(account.userId()).orElseThrow();
                preferences.agreedAtSignUp(user, account.source());
            });
        }
        safely("a welcome", () -> planner.welcome(account.userId()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void eventJoined(EventJoined joined) {
        safely("an event confirmation", () -> planner.joined(joined.userId(), joined.eventId(), joined.today()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void accountChanged(AccountChanged change) {
        safely("a security notice", () -> planner.changed(change.userId(), change.what()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void squadGoalReached(SquadGoalReached goal) {
        for (UUID member : goal.memberIds()) safely("a squad email", () -> planner.squadGoal(member, goal, Instant.now()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void squadGoalUndone(SquadGoalUndone goal) {
        safely("a change to a squad email", () -> planner.squadGoalUndone(goal));
    }

    private void safely(String what, Runnable work) {
        try {
            TransactionTemplate fresh = new TransactionTemplate(transactions);
            fresh.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            fresh.executeWithoutResult(status -> work.run());
        } catch (RuntimeException e) {
            log.error("Couldn't save {}", what, e);
        }
    }
}
