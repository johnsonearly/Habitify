package com.johnson.habit.dto.email;

import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.entity.enums.EmailState;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What the admin pages show. Addresses are mostly hidden, and what an email said isn't shown at all. */
public final class AdminEmailDTO {
    private AdminEmailDTO() {
    }

    /**
     * @param missing what still has to be set in the environment, by name. Never a value.
     * @param problem why nothing goes out at the moment, or null
     */
    public record Sender(String provider, boolean ready, List<String> missing, String from, String replyTo, String supportAddress,
                         boolean hasMailingAddress, boolean hasWebhook, String problem) {
    }

    /** @param refused reports without a right signature since the server started, @param lastReport null before the first one */
    public record Webhook(Instant lastReport, long refused, Instant lastRefused) {
    }

    /** @param counts how many emails are in each state. States without any are left out. */
    public record Overview(Sender sender, Webhook webhook, Map<EmailState, Long> counts) {
    }

    /**
     * @param to       mostly hidden: j***@example.com
     * @param canRetry whether trying again could still help
     */
    public record Message(UUID id, EmailKind kind, EmailState state, String to, int attempts, String problem, Instant createdAt,
                          Instant nextAttemptAt, Instant acceptedAt, Instant delayedAt, Instant deliveredAt, boolean canRetry) {
    }

    public record Messages(List<Message> items, int page, int pages, long total) {
    }

    public record WebhookProblem(String id, String type, UUID messageId, String problem, Instant at) {
    }

    public record Automatic(EmailKind kind, boolean enabled) {
    }

    public record Action(Instant at, String admin, String action, UUID subjectId, String detail) {
    }

    public record TestRequest(@NotNull EmailKind kind, @NotBlank @Email String to) {
    }

    public record SwitchRequest(@NotNull Boolean enabled) {
    }
}
