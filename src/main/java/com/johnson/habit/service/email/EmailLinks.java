package com.johnson.habit.service.email;

import com.johnson.habit.entity.EmailPreference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/** Every address an email can point to. The token in some of them only opens that person's email choices. */
@Component
public class EmailLinks {
    private final String site;
    private final String api;

    public EmailLinks(@Value("${app.frontend-url}") String site, @Value("${app.api-url:}") String api) {
        this.site = withoutSlash(site);
        // On Vercel the website passes /api on, so its own address works for both.
        this.api = api.isBlank() ? this.site : withoutSlash(api);
    }

    public String to(String path) {
        return site + path;
    }

    public String preferences(EmailPreference preference) {
        return site + "/email-preferences?token=" + preference.getToken();
    }

    /** The same page, with the one thing they came for on top. */
    public String stop(EmailPreference preference, UUID messageId) {
        return preferences(preference) + "&from=" + messageId;
    }

    /** For the unsubscribe button mail programs show next to the sender (RFC 8058). */
    public Map<String, String> unsubscribeHeaders(EmailPreference preference, UUID messageId) {
        String url = api + "/api/v1/email/open/unsubscribe?token=" + preference.getToken() + "&from=" + messageId;
        return Map.of("List-Unsubscribe", "<" + url + ">", "List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
    }

    private static String withoutSlash(String url) {
        return url.strip().replaceAll("/+$", "");
    }
}
