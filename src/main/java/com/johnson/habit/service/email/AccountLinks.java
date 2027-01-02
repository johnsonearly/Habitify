package com.johnson.habit.service.email;

import com.johnson.habit.entity.AccountLink;
import com.johnson.habit.entity.AccountLink.Purpose;
import com.johnson.habit.entity.UserEntity;
import com.johnson.habit.repository.AccountLinkRepository;
import com.johnson.habit.response.exception.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

/** Makes and checks the links that confirm an address or set a new password. */
@Component
@RequiredArgsConstructor
@Transactional
public class AccountLinks {
    static final Duration CONFIRM_FOR = Duration.ofDays(3);
    static final Duration RESET_FOR = Duration.ofHours(1);

    private final AccountLinkRepository links;
    private final EmailLinks addresses;

    /** The address to put in an email. What makes it work isn't kept anywhere else. */
    public String create(UserEntity user, Purpose purpose, Instant now) {
        String token = EmailPreferences.newToken();
        AccountLink link = new AccountLink();
        link.setUser(user);
        link.setPurpose(purpose);
        link.setTokenHash(hash(token));
        link.setAddress(user.getEmail());
        link.setCreatedAt(now);
        link.setExpiresAt(now.plus(purpose == Purpose.CONFIRM_EMAIL ? CONFIRM_FOR : RESET_FOR));
        links.save(link);
        // After the #, so that it never reaches a server's log or another website.
        return addresses.to((purpose == Purpose.CONFIRM_EMAIL ? "/confirm-email#" : "/reset-password#") + token);
    }

    /** Whatever is wrong with it, the answer is the same, and it says what to do next. */
    public AccountLink use(String token, Purpose purpose, Instant now) {
        return find(token, purpose).filter(link -> link.getUsedAt() == null && now.isBefore(link.getExpiresAt()))
                // The account has another address by now.
                .filter(link -> link.getAddress().equalsIgnoreCase(link.getUser().getEmail()))
                .map(link -> {
                    link.setUsedAt(now);
                    return link;
                }).orElseThrow(() -> ApiException.badRequest("This link was already used or is too old. Ask for a new one."));
    }

    public Optional<AccountLink> find(String token, Purpose purpose) {
        return token == null || token.isBlank() ? Optional.empty() : links.findForUpdate(hash(token.strip()), purpose);
    }

    public void closeAll(UserEntity user, Purpose purpose, Instant now) {
        links.closeAll(user.getId(), purpose, now);
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
