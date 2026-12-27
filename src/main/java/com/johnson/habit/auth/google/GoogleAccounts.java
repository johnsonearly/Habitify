package com.johnson.habit.auth.google;

import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.EventType;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.service.EventLog;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

/** Decides which SquadUp account a Google account belongs to. Matches on Google's own id, never on email. */
@Service
@RequiredArgsConstructor
@Transactional
public class GoogleAccounts {
    private final UserRepository users;
    private final EventLog events;

    /** {@code username} is who is signed in afterwards, or null when nobody is. */
    public record Outcome(Result result, String username) {
    }

    public Outcome signIn(OidcUser google) {
        UserEntity known = users.findByGoogleId(google.getSubject());
        if (known != null) return new Outcome(Result.WELCOME_BACK, known.getUsername());
        if (google.getEmail() == null || !Boolean.TRUE.equals(google.getEmailVerified())) return new Outcome(Result.FAILED, null);
        // Emails typed at sign-up are never checked. Joining accounts by email would let someone register
        // another person's address and wait for them, so the owner connects Google from inside the account.
        if (users.existsByEmailIgnoreCase(google.getEmail())) return new Outcome(Result.EMAIL_IN_USE, null);

        UserEntity user = new UserEntity();
        user.setGoogleId(google.getSubject());
        user.setEmail(google.getEmail());
        user.setName(google.getFullName() == null ? "SquadUp member" : google.getFullName());
        user.setUsername(usernameFor(google.getGivenName()));
        users.save(user);
        events.record(user.getId(), EventType.USER_REGISTERED, null);
        return new Outcome(Result.NEW, user.getUsername());
    }

    public Outcome connect(String username, OidcUser google) {
        UserEntity user = users.findByUsernameForUpdate(username);
        UserEntity owner = users.findByGoogleId(google.getSubject());
        if (user == null) return new Outcome(Result.FAILED, null);
        if (owner != null && !owner.getId().equals(user.getId())) return new Outcome(Result.GOOGLE_IN_USE, null);
        user.setGoogleId(google.getSubject());
        return new Outcome(Result.CONNECTED, null);
    }

    /** Not taken from the email address: other people may see it. */
    private static String usernameFor(String givenName) {
        String start = givenName == null ? "" : givenName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return (start.isEmpty() ? "member" : start) + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Sent to the frontend as {@code /oauth/callback?result=...}. */
    public enum Result {
        WELCOME_BACK, NEW, CONNECTED, EMAIL_IN_USE, GOOGLE_IN_USE, CANCELLED, FAILED
    }
}
