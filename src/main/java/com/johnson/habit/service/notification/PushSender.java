package com.johnson.habit.service.notification;

import com.johnson.habit.dto.notification.PushSubscriptionRequest;
import com.johnson.habit.entity.PushSubscription;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;

/** Talks to browser push services (Web Push, RFC 8030), signed with this server's VAPID keys (RFC 8292). */
@Component
@Slf4j
public class PushSender {
    public enum Result {
        ACCEPTED,
        TRY_LATER,
        /** The browser unsubscribed or its subscription expired. */
        GONE,
        REJECTED
    }

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    private final String publicKey;
    private final String subject;
    private final ECPrivateKey privateKey;
    private final Set<String> allowedHosts;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();

    public PushSender(PushKeyStore keys,
                      @Value("${push.vapid.subject}") String subject,
                      // The address comes from the client, so only known push services may be called.
                      @Value("${push.allowed-hosts:fcm.googleapis.com,.push.services.mozilla.com,.notify.windows.com,.push.apple.com}")
                      Set<String> allowedHosts) {
        this.publicKey = keys.publicKey();
        this.privateKey = PushEncryption.privateKey(keys.privateKey());
        this.subject = subject.trim();
        this.allowedHosts = allowedHosts;
    }

    public String publicKey() {
        return publicKey;
    }

    public boolean accepts(PushSubscriptionRequest request) {
        try {
            PushEncryption.publicKey(request.p256dh());
            return Base64.getUrlDecoder().decode(request.auth()).length == 16 && isAllowed(URI.create(request.endpoint()));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private boolean isAllowed(URI endpoint) {
        String host = endpoint.getHost();
        if (host == null || endpoint.getUserInfo() != null) return false;
        boolean known = allowedHosts.stream().anyMatch(a -> a.startsWith(".") ? host.endsWith(a) : host.equals(a));
        // Plain http only for a stand-in on this machine, and only if someone listed it.
        boolean local = "http".equals(endpoint.getScheme()) && host.equals("localhost");
        return known && (local || ("https".equals(endpoint.getScheme()) && endpoint.getPort() == -1));
    }

    public Result send(PushSubscription subscription, String payload) {
        try {
            URI endpoint = URI.create(subscription.getEndpoint());
            if (!isAllowed(endpoint)) return Result.REJECTED;
            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(10))
                    .header("TTL", "1800")
                    .header("Urgency", "normal")
                    .header("Content-Encoding", "aes128gcm")
                    .header("Content-Type", "application/octet-stream")
                    .header("Authorization", "vapid t=" + token(endpoint) + ", k=" + publicKey)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(PushEncryption.encrypt(
                            payload.getBytes(StandardCharsets.UTF_8), subscription.getP256dh(), subscription.getAuth())))
                    .build();
            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 200 && status < 300) return Result.ACCEPTED;
            log.warn("Push service {} answered {}", endpoint.getHost(), status);
            if (status == 404 || status == 410) return Result.GONE;
            return status == 429 || status >= 500 ? Result.TRY_LATER : Result.REJECTED;
        } catch (IOException e) {
            log.warn("Couldn't reach a push service: {}", e.toString());
            return Result.TRY_LATER;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.TRY_LATER;
        } catch (RuntimeException e) {
            log.error("Couldn't build a push message", e);
            return Result.REJECTED;
        }
    }

    /** Proves to the push service who is sending. */
    private String token(URI endpoint) {
        String port = endpoint.getPort() == -1 ? "" : ":" + endpoint.getPort();
        long expires = Instant.now().plus(Duration.ofHours(12)).getEpochSecond();
        String head = B64.encodeToString("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));
        String claims = B64.encodeToString("{\"aud\":\"%s://%s%s\",\"exp\":%d,\"sub\":\"%s\"}"
                .formatted(endpoint.getScheme(), endpoint.getHost(), port, expires, subject).getBytes(StandardCharsets.UTF_8));
        try {
            Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
            signature.initSign(privateKey);
            signature.update((head + "." + claims).getBytes(StandardCharsets.US_ASCII));
            return head + "." + claims + "." + B64.encodeToString(signature.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
