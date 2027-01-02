package com.johnson.habit.service;

import com.johnson.habit.entity.AccountLink;
import com.johnson.habit.entity.AccountLink.Purpose;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.repository.EmailMessageRepository;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.email.AccountChanged;
import com.johnson.habit.service.email.AccountLinks;
import com.johnson.habit.service.email.EmailPlanner;
import com.johnson.habit.service.email.EmailSettings;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Getting back into an account, and showing that an address is really theirs. Signing in itself works as before. */
@Service
@RequiredArgsConstructor
@Transactional
public class AccountAccess {
    private static final int RESETS_PER_HOUR = 3;
    private static final int CONFIRMATIONS_PER_DAY = 5;
    private static final int SHORTEST_PASSWORD = 8;
    /** BCrypt doesn't look any further. */
    private static final int LONGEST_PASSWORD_BYTES = 72;

    private final UserRepository users;
    private final EmailMessageRepository messages;
    private final AccountLinks links;
    private final EmailPlanner planner;
    private final EmailSettings settings;
    private final PasswordEncoder encoder;
    private final ApplicationEventPublisher publisher;

    /** Never says whether there is such an account. Several accounts can share an address: each gets its own link. */
    public void forgot(String login) {
        if (!settings.isReady()) throw ApiException.conflict("We can't send emails right now, so we can't reset your password. Please try again later.");
        String who = login.strip();
        UserEntity named = users.findByUsername(who);
        List<UserEntity> found = named != null ? List.of(named) : who.contains("@") ? users.findTop5ByEmailIgnoreCaseOrderByCreatedAtDesc(who) : List.of();
        Instant now = Instant.now();
        for (UserEntity user : found) {
            if (messages.countByUserIdAndKindAndCreatedAtAfter(user.getId(), EmailKind.PASSWORD_RESET, now.minus(Duration.ofHours(1))) < RESETS_PER_HOUR) {
                planner.passwordReset(user, now);
            }
        }
    }

    /** Sessions on other devices end, because whoever they belong to may be the reason for the new password. */
    public void reset(String token, String password) {
        if (password == null || password.length() < SHORTEST_PASSWORD) {
            throw ApiException.badRequest("Use at least " + SHORTEST_PASSWORD + " characters for your password.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > LONGEST_PASSWORD_BYTES) throw ApiException.badRequest("That password is too long. Use up to 72 characters.");
        Instant now = Instant.now();
        AccountLink link = links.use(token, Purpose.RESET_PASSWORD, now);
        UserEntity user = users.findByUsernameForUpdate(link.getUser().getUsername());
        user.setPassword(encoder.encode(password));
        user.setPasswordChangedAt(now);
        if (user.getEmailVerifiedAt() == null) user.setEmailVerifiedAt(now); // the link only was in an email to that address
        links.closeAll(user, Purpose.RESET_PASSWORD, now);
        publisher.publishEvent(new AccountChanged(user.getId(), AccountChanged.What.PASSWORD_CHANGED));
    }

    /** Opening the link again afterwards is fine. */
    public void confirm(String token) {
        boolean already = links.find(token, Purpose.CONFIRM_EMAIL).filter(link -> link.getUsedAt() != null)
                .filter(link -> link.getAddress().equalsIgnoreCase(link.getUser().getEmail()))
                .map(link -> link.getUser().getEmailVerifiedAt() != null).orElse(false);
        if (already) return;
        Instant now = Instant.now();
        AccountLink link = links.use(token, Purpose.CONFIRM_EMAIL, now);
        users.findByUsernameForUpdate(link.getUser().getUsername()).setEmailVerifiedAt(now);
    }

    public void askForConfirmation(String username) {
        UserEntity user = users.findByUsernameForUpdate(username);
        if (user == null) throw ApiException.notFound("User not found");
        if (user.getEmailVerifiedAt() != null) return;
        if (!settings.isReady()) throw ApiException.conflict("We can't send emails right now. Please try again later.");
        Instant now = Instant.now();
        if (messages.countByUserIdAndKindAndCreatedAtAfter(user.getId(), EmailKind.EMAIL_CONFIRMATION, now.minus(Duration.ofDays(1))) >= CONFIRMATIONS_PER_DAY) {
            throw ApiException.conflict("We've sent a few of these already. Look in your spam folder, or try again tomorrow.");
        }
        if (!planner.confirmation(user, now)) throw ApiException.conflict("We can't send anything to this address.");
    }
}
