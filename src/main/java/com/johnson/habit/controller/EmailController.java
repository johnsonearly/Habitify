package com.johnson.habit.controller;

import com.johnson.habit.dto.email.EmailLinkDTO;
import com.johnson.habit.dto.email.EmailPreferencesDTO;
import com.johnson.habit.dto.email.EmailSenderDTO;
import com.johnson.habit.response.SuccessResponse;
import com.johnson.habit.response.exception.ApiException;
import com.johnson.habit.service.AccountAccess;
import com.johnson.habit.service.email.EmailPreferences;
import com.johnson.habit.service.email.EmailProvider;
import com.johnson.habit.service.email.EmailSettings;
import com.johnson.habit.service.email.EmailWebhooks;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.UUID;

/** Someone's own emails. What is under /open works without signing in, because it is reached from an email. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/email")
public class EmailController {
    private static final int MAX_NEWS_BYTES = 256 * 1024;

    private final EmailPreferences preferences;
    private final EmailWebhooks webhooks;
    private final EmailSettings settings;
    private final AccountAccess access;
    private final EmailProvider provider;

    @GetMapping("/preferences")
    public SuccessResponse<EmailPreferencesDTO> get(Authentication auth) {
        return SuccessResponse.ok("Email preferences found", preferences.get(auth.getName()));
    }

    @PutMapping("/preferences")
    public SuccessResponse<EmailPreferencesDTO> save(Authentication auth, @RequestBody EmailPreferencesDTO wanted) {
        return SuccessResponse.ok("Email preferences saved", preferences.save(auth.getName(), wanted));
    }

    /** Sends the link that shows an address is theirs once more. */
    @PostMapping("/confirmation")
    public SuccessResponse<Void> confirmation(Authentication auth) {
        access.askForConfirmation(auth.getName());
        return SuccessResponse.ok("It's on its way", null);
    }

    /** Who would be writing. Has to be shown where people are asked whether they want emails, also before they have an account. */
    @GetMapping("/open/sender")
    public SuccessResponse<EmailSenderDTO> sender() {
        String contact = settings.supportContact() == null ? settings.replyAddress() : settings.supportContact();
        return SuccessResponse.ok("Sender found", new EmailSenderDTO(settings.getFromName(), settings.postalAddress(), contact, settings.canSendCommercial()));
    }

    @GetMapping("/open/preferences")
    public SuccessResponse<EmailLinkDTO> open(@RequestParam String token, @RequestParam(required = false) UUID from) {
        return SuccessResponse.ok("Email preferences found", preferences.open(token, from));
    }

    @PutMapping("/open/preferences")
    public SuccessResponse<EmailLinkDTO> saveOpen(@RequestParam String token, @RequestParam(required = false) UUID from, @RequestBody EmailLinkDTO wanted) {
        return SuccessResponse.ok("Email preferences saved", preferences.save(token, from, wanted));
    }

    /** The unsubscribe button of mail programs, which posts "List-Unsubscribe=One-Click" and expects an empty 200. */
    @PostMapping("/open/unsubscribe")
    public ResponseEntity<Void> unsubscribe(@RequestParam String token, @RequestParam(required = false) UUID from) {
        preferences.unsubscribe(token, from);
        return ResponseEntity.ok().build();
    }

    /** From the provider: what became of emails. Read byte by byte, because the signature is over exactly those. */
    @PostMapping("/open/webhook/{name}")
    public ResponseEntity<Void> news(@PathVariable String name, HttpServletRequest request) throws IOException {
        if (!provider.name().equals(name)) throw ApiException.notFound("Unknown provider");
        byte[] body;
        try (InputStream in = request.getInputStream()) {
            body = in.readNBytes(MAX_NEWS_BYTES);
        }
        Instant now = Instant.now();
        EmailProvider.Report report;
        try {
            report = provider.read(request::getHeader, body, now);
        } catch (SecurityException e) {
            webhooks.refused(now);
            throw ApiException.forbidden("Not signed by the provider");
        }
        try {
            webhooks.take(report, now);
        } catch (RuntimeException e) {
            webhooks.failed(report, e, now);
            return ResponseEntity.internalServerError().build(); // the provider sends it again later
        }
        return ResponseEntity.ok().build();
    }
}
