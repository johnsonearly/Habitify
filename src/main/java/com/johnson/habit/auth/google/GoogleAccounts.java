package com.johnson.habit.auth.google;

import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.entity.enums.ConsentSource;
import com.johnson.habit.entity.enums.EventType;
import com.johnson.habit.repository.UserRepository;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.EventLog;
import com.johnson.habit.service.MinimumAge;
import com.johnson.habit.service.email.AccountChanged;
import com.johnson.habit.service.email.AccountCreated;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

/** Decides which SquadUp account a Google account belongs to. Matches on Google's own id, never on email. */
@Service
@RequiredArgsConstructor
@Transactional
public class GoogleAccounts {
    private final UserRepository users;
    private final EventLog events;
    private final ApplicationEventPublisher publisher;

    /** {@code username} is who is signed in afterwards, or null when nobody is. {@code newcomer} only comes with NEW. */
    public record Outcome(Result result, String username, Newcomer newcomer) {
        Outcome(Result result, String username) {
            this(result, username, null);
        }
    }

    /** Someone Google vouched for who has no account yet. */
    public record Newcomer(String googleId, String email, String name, String givenName) {
    }

    public Outcome signIn(OidcUser google) {
        UserEntity known = users.findByGoogleId(google.getSubject());
        if (known != null) return new Outcome(Result.WELCOME_BACK, known.getUsername());
        if (google.getEmail() == null || !Boolean.TRUE.equals(google.getEmailVerified())) return new Outcome(Result.FAILED, null);
        // Emails typed at sign-up are never checked. Joining accounts by email would let someone register
        // another person's address and wait for them, so the owner connects Google from inside the account.
        if (users.existsByEmailIgnoreCase(google.getEmail())) return new Outcome(Result.EMAIL_IN_USE, null);

        // No account yet: Google doesn't say how old someone is, so we ask first. See register.
        return new Outcome(Result.NEW, null, new Newcomer(google.getSubject(), google.getEmail(),
                google.getFullName() == null ? "SquadUp member" : google.getFullName(), google.getGivenName()));
    }

    /** Creates the account once the person has given their date of birth. Answers with the new username. */
    public String register(Newcomer person, String dateOfBirth, boolean emailUpdates, LocalDate today) {
        int age = MinimumAge.check(dateOfBirth, today);
        // Checked again, because time has passed since Google sent them back.
        if (users.findByGoogleId(person.googleId()) != null || users.existsByEmailIgnoreCase(person.email())) {
            throw ApiException.conflict("You already have an account. Sign in instead.");
        }
        UserEntity user = new UserEntity();
        user.setGoogleId(person.googleId());
        user.setEmail(person.email());
        user.setName(person.name());
        user.setUsername(usernameFor(person.givenName()));
        user.setAge(age);
        user.setEmailVerifiedAt(Instant.now()); // Google only sends people here whose address it checked
        users.save(user);
        events.record(user.getId(), EventType.USER_REGISTERED, null);
        publisher.publishEvent(new AccountCreated(user.getId(), emailUpdates, ConsentSource.GOOGLE_SIGN_UP));
        return user.getUsername();
    }

    public Outcome connect(String username, OidcUser google) {
        UserEntity user = users.findByUsernameForUpdate(username);
        UserEntity owner = users.findByGoogleId(google.getSubject());
        if (user == null) return new Outcome(Result.FAILED, null);
        if (owner != null && !owner.getId().equals(user.getId())) return new Outcome(Result.GOOGLE_IN_USE, null);
        boolean isNew = !google.getSubject().equals(user.getGoogleId());
        user.setGoogleId(google.getSubject());
        if (user.getEmailVerifiedAt() == null && Boolean.TRUE.equals(google.getEmailVerified()) && google.getEmail() != null && google.getEmail().equalsIgnoreCase(user.getEmail())) {
            user.setEmailVerifiedAt(Instant.now());
        }
        if (isNew) publisher.publishEvent(new AccountChanged(user.getId(), AccountChanged.What.GOOGLE_CONNECTED));
        return new Outcome(Result.CONNECTED, null);
    }

    /** Not taken from the email address: other people may see it. */
    private static String usernameFor(String givenName) {
        String start = givenName == null ? "" : givenName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return (start.isEmpty() ? "member" : start) + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Sent to the frontend as {@code /oauth/callback?result=...}. NEW still has to give a date of birth. */
    public enum Result {
        WELCOME_BACK, NEW, CONNECTED, EMAIL_IN_USE, GOOGLE_IN_USE, CANCELLED, FAILED
    }
}
