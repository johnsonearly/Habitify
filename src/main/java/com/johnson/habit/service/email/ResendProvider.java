package com.johnson.habit.service.email;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;

/** https://resend.com/docs. Plain HTTPS, because some hosts block the ports that SMTP needs. */
@Component
@Slf4j
@ConditionalOnProperty(name = "email.provider", havingValue = "resend", matchIfMissing = true)
public class ResendProvider implements EmailProvider {
    private static final String API = "https://api.resend.com";
    /** Comes back with every piece of news, so it can be matched even before our own answer is saved. */
    private static final String TAG = "message";
    private static final Duration TOLERANCE = Duration.ofMinutes(5);

    private final EmailSettings settings;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();

    public ResendProvider(EmailSettings settings, ObjectMapper json) {
        this.settings = settings;
        this.json = json;
    }

    @Override
    public String name() {
        return "resend";
    }

    @Override
    public Answer send(Email email) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("from", email.from());
        body.put("to", List.of(email.to()));
        if (email.replyTo() != null) body.put("reply_to", email.replyTo());
        body.put("subject", email.subject());
        body.put("html", email.html());
        body.put("text", email.text());
        if (!email.headers().isEmpty()) body.put("headers", email.headers());
        body.put("tags", List.of(Map.of("name", TAG, "value", email.id().toString())));
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create((settings.getApiUrl().isBlank() ? API : settings.getApiUrl()) + "/emails"))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + settings.getApiKey().trim())
                    .header("Content-Type", "application/json")
                    .header("Idempotency-Key", email.id().toString())
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            return answer(response.statusCode(), response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Answer(Result.TRY_LATER, null, "Stopped while sending");
        } catch (IOException e) {
            return new Answer(Result.TRY_LATER, null, "The provider couldn't be reached");
        }
    }

    /** https://resend.com/docs/api-reference/errors */
    private Answer answer(int status, String body) {
        JsonNode answer = parse(body);
        if (status / 100 == 2) return new Answer(Result.ACCEPTED, text(answer, "id"), null);
        String error = text(answer, "name");
        // Only the name of the error: its message can repeat an address.
        String problem = "The provider answered " + status + (error == null ? "" : " (" + error + ")");
        return switch (status) {
            case 401, 403 -> new Answer(Result.PAUSE, null, problem + ". Check the API key and that the sender's domain is verified");
            case 429 -> new Answer(Result.PAUSE, null, problem + ". A sending limit was reached");
            // The same email is still on its way through an earlier try.
            case 409 -> new Answer("concurrent_idempotent_requests".equals(error) ? Result.TRY_LATER : Result.REJECTED, null, problem);
            default -> new Answer(status >= 500 ? Result.TRY_LATER : Result.REJECTED, null, problem);
        };
    }

    /** Signed the Svix way: https://docs.svix.com/receiving/verifying-payloads/how-manual */
    @Override
    public Report read(Function<String, String> header, byte[] body, Instant now) {
        String id = header.apply("svix-id");
        String timestamp = header.apply("svix-timestamp");
        if (!settings.hasWebhook() || id == null || id.length() > 100 || timestamp == null || !isSigned(id, timestamp, body, header.apply("svix-signature"))) {
            throw new SecurityException("Unknown sender");
        }
        try {
            // An old one that someone recorded isn't believed again.
            if (Duration.between(Instant.ofEpochSecond(Long.parseLong(timestamp)), now).abs().compareTo(TOLERANCE) > 0) {
                throw new SecurityException("Too old");
            }
        } catch (NumberFormatException | DateTimeException e) {
            throw new SecurityException("No time");
        }

        JsonNode event = parse(new String(body, StandardCharsets.UTF_8));
        JsonNode data = event.path("data");
        String type = String.valueOf(text(event, "type"));
        type = type.length() > 60 ? type.substring(0, 60) : type;
        News news = switch (type) {
            case "email.sent" -> News.SENT;
            case "email.delivery_delayed" -> News.DELAYED;
            case "email.delivered" -> News.DELIVERED;
            case "email.bounced" -> News.BOUNCED;
            case "email.complained" -> News.COMPLAINED;
            case "email.clicked" -> News.CLICKED;
            case "email.failed", "email.suppressed" -> News.FAILED;
            default -> null; // including opens, which we don't look at
        };
        String message = text(data.path("tags"), TAG);
        if (news == null || message == null) return new Report(id, type, null);
        try {
            boolean permanent = news == News.BOUNCED && "Permanent".equals(text(data.path("bounce"), "type"));
            return new Report(id, type, new Delivery(UUID.fromString(message), news, permanent, when(text(event, "created_at"), now)));
        } catch (IllegalArgumentException e) {
            return new Report(id, type, null); // not one of ours
        }
    }

    /** Reports can arrive in another order than things happened. */
    private static Instant when(String time, Instant now) {
        try {
            Instant at = time == null ? now : Instant.parse(time);
            return at.isAfter(now) ? now : at;
        } catch (DateTimeException e) {
            return now;
        }
    }

    private boolean isSigned(String id, String timestamp, byte[] body, String signatures) {
        if (signatures == null) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(settings.webhookKey(), "HmacSHA256"));
            mac.update((id + "." + timestamp + ".").getBytes(StandardCharsets.UTF_8));
            byte[] expected = Base64.getEncoder().encode(mac.doFinal(body));
            // There can be several while the secret is being replaced.
            return Arrays.stream(signatures.split(" ")).filter(signature -> signature.startsWith("v1,"))
                    .anyMatch(signature -> MessageDigest.isEqual(expected, signature.substring(3).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            log.warn("EMAIL_WEBHOOK_SECRET isn't a signing secret, so reports about emails are turned away");
            return false;
        }
    }

    private JsonNode parse(String body) {
        try {
            JsonNode node = json.readTree(body);
            return node == null ? json.createObjectNode() : node;
        } catch (JacksonException e) {
            return json.createObjectNode();
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isString() ? value.stringValue() : null;
    }
}
