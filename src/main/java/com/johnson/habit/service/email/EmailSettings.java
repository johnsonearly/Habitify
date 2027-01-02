package com.johnson.habit.service.email;

import lombok.Data;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;

/** Who emails come from and how they get out (email.* in application.properties, docs/EMAIL.md). Without a key and a sender, none are made. */
@Component
@Data
@ConfigurationProperties(prefix = "email")
public class EmailSettings {
    private static final Pattern ADDRESS = Pattern.compile("[^\\s@<>\",;:()\\\\]+@[^\\s@<>\",;:()\\\\]+\\.[^\\s@<>\",;:()\\\\.]{2,}");
    /** Which EmailProvider is used. */
    private String provider = "resend";
    @ToString.Exclude
    private String apiKey = "";
    private String apiUrl = "";
    /** What the provider signs its news with. */
    @ToString.Exclude
    private String webhookSecret = "";

    private String fromAddress = "";
    private String fromName = "SquadUp";
    private String replyTo = "";
    private String supportAddress = "";
    /** Commercial messages have to say where the sender can be reached by post. */
    private String mailingAddress = "";
    /** Between two emails, to stay under the provider's limit per second. */
    private long pauseMillis = 150;

    public boolean isReady() {
        return missing().isEmpty();
    }

    /** What still has to be set before anything can be sent, by the name it has in the environment. */
    public List<String> missing() {
        List<String> missing = new ArrayList<>();
        if (isPlaceholder(apiKey)) missing.add("EMAIL_PROVIDER_API_KEY");
        if (isPlaceholder(fromAddress) || !isAddress(fromAddress)) missing.add("EMAIL_FROM_ADDRESS");
        return missing;
    }

    /** What commercial messages need on top of that (EmailKind.Group). */
    public boolean canSendCommercial() {
        return isReady() && !isPlaceholder(mailingAddress);
    }

    public boolean hasWebhook() {
        if (isPlaceholder(webhookSecret)) return false;
        try {
            return webhookKey().length > 0;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    byte[] webhookKey() {
        String secret = webhookSecret.trim();
        return Base64.getDecoder().decode(secret.startsWith("whsec_") ? secret.substring(6) : secret);
    }

    public String sender() {
        return "\"" + fromName.replaceAll("[\"\\\\\r\n]", "") + "\" <" + fromAddress.trim() + ">";
    }

    public String replyAddress() {
        return isAddress(replyTo) ? replyTo.trim() : null;
    }

    public String supportContact() {
        return isAddress(supportAddress) ? supportAddress.trim() : null;
    }

    /** At the bottom of every email, and next to the question whether someone wants them. */
    public String postalAddress() {
        return isPlaceholder(mailingAddress) ? null : mailingAddress.strip();
    }

    /** Good enough to try. Only an answer from its mail server says more. */
    public static boolean isAddress(String text) {
        return text != null && text.length() <= 254 && ADDRESS.matcher(text.trim()).matches();
    }

    /** Left empty, or copied from .env.example as it was. */
    private static boolean isPlaceholder(String value) {
        return value == null || value.isBlank() || value.startsWith("your_");
    }
}
