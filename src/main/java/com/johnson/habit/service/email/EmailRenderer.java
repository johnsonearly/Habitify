package com.johnson.habit.service.email;

import com.johnson.habit.service.email.EmailContent.Block;
import com.johnson.habit.service.email.EmailContent.Look;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns blocks into an email: tables and inline styles, because that is what every mail program understands, and a
 * plain text version that says the same. Everything a person typed is escaped first.
 */
@Component
public class EmailRenderer {
    /** The reader's first name. */
    static final String NAME = "{name}";
    private static final Pattern LINK = Pattern.compile("\\[([^\\]\\n]+)]\\((https?://[^\\s)]+)\\)");
    private static final Pattern BOLD = Pattern.compile("\\*\\*([^*\\n]+)\\*\\*");
    private static final Pattern ITALIC = Pattern.compile("\\*([^*\\n]+)\\*");

    private final EmailSettings settings;

    public EmailRenderer(EmailSettings settings) {
        this.settings = settings;
    }

    /**
     * @param reason         why they get it, in one line
     * @param preferencesUrl where they can change that
     * @param unsubscribeUrl for everything they can choose, null for messages about the account itself
     */
    public record Footer(String reason, String preferencesUrl, String unsubscribeUrl) {
    }

    public record Rendered(String html, String text) {
    }

    private record Palette(String page, String card, String ink, String soft, String accent, String buttonInk, String link, String headingFont) {
    }

    private static final Palette SQUADUP = new Palette("#f4f5f3", "#ffffff", "#18181b", "#52525b", "#16a34a", "#ffffff", "#15803d",
            "Inter,Helvetica,Arial,sans-serif");
    private static final Palette HUSS = new Palette("#0a1033", "#10194a", "#ffffff", "#c9d1f5", "#b9f23d", "#10194a", "#5cc8ff",
            "Impact,'Arial Black','Helvetica Neue',Arial,sans-serif");

    public Rendered render(String subject, String previewText, EmailContent content, String name, Footer footer) {
        Palette look = content.look() == Look.HUSS ? HUSS : SQUADUP;
        StringBuilder html = new StringBuilder();
        StringBuilder text = new StringBuilder();
        for (Block block : content.blocks()) add(block, look, content.look() == Look.HUSS, name, html, text);
        return new Rendered(page(subject, previewText, look, html, footer), text.append(footer(footer)).toString());
    }

    private void add(Block block, Palette look, boolean loud, String name, StringBuilder html, StringBuilder text) {
        String words = block.text() == null ? "" : block.text().replace(NAME, name).strip();
        String row = "<tr><td style=\"padding:0 32px 20px;";
        switch (block.type()) {
            case HEADING -> {
                html.append(row).append("font-family:").append(look.headingFont()).append(";font-size:28px;line-height:1.15;font-weight:800;color:")
                        .append(loud ? "#ffc928" : look.ink()).append(loud ? ";text-transform:uppercase;letter-spacing:0.5px" : "").append("\"><h1 style=\"margin:0;font-size:28px;line-height:1.15;font-weight:800\">")
                        .append(escape(words)).append("</h1></td></tr>");
                text.append(words.toUpperCase()).append("\n\n");
            }
            case PARAGRAPH -> {
                html.append(row).append("font-size:16px;line-height:1.6;color:").append(look.ink()).append("\">").append(inline(words, look)).append("</td></tr>");
                text.append(plain(words)).append("\n\n");
            }
            case LIST -> {
                html.append(row).append("font-size:16px;line-height:1.6;color:").append(look.ink()).append("\"><ul style=\"margin:0;padding-left:20px\">");
                words.lines().filter(line -> !line.isBlank()).forEach(line -> {
                    html.append("<li style=\"margin-bottom:6px\">").append(inline(line.strip(), look)).append("</li>");
                    text.append("- ").append(plain(line.strip())).append('\n');
                });
                html.append("</ul></td></tr>");
                text.append('\n');
            }
            case BUTTON -> {
                html.append(row).append("padding-top:4px\"><table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\"><tr><td bgcolor=\"").append(look.accent())
                        // Outlook for Windows ignores the padding of a link, so it gets its own.
                        .append("\" style=\"mso-padding-alt:14px 26px;border-radius:").append(loud ? "8px" : "999px").append(";background:").append(look.accent()).append("\"><a href=\"").append(escape(block.url()))
                        .append("\" style=\"display:inline-block;padding:14px 26px;font-size:16px;font-weight:800;text-decoration:none;color:")
                        .append(look.buttonInk()).append("\">").append(escape(words)).append("</a></td></tr></table></td></tr>");
                text.append(words).append(": ").append(block.url()).append("\n\n");
            }
            case IMAGE -> {
                html.append(row).append("\"><img src=\"").append(escape(block.url())).append("\" alt=\"").append(escape(words))
                        .append("\" width=\"496\" style=\"display:block;width:100%;max-width:496px;height:auto;border:0;border-radius:8px;color:")
                        .append(look.soft()).append(";font-size:14px\"></td></tr>");
                if (!words.isEmpty()) text.append('[').append(words).append("]\n\n");
            }
            case DIVIDER -> {
                html.append(row).append("\"><div style=\"border-top:1px solid ").append(loud ? "#2f3d86" : "#e4e4e7").append(";font-size:0;line-height:0\">&nbsp;</div></td></tr>");
                text.append("----------\n\n");
            }
        }
    }

    private String page(String subject, String previewText, Palette look, CharSequence rows, Footer footer) {
        String wordmark = "<span style=\"color:" + look.ink() + "\">Squad</span><span style=\"color:" + look.accent() + "\">Up</span>";
        StringBuilder end = new StringBuilder(escape(footer.reason())).append(" <a href=\"").append(escape(footer.preferencesUrl()))
                .append("\" style=\"color:").append(look.soft()).append("\">Choose your emails</a>");
        if (footer.unsubscribeUrl() != null) {
            end.append(" &middot; <a href=\"").append(escape(footer.unsubscribeUrl())).append("\" style=\"color:").append(look.soft()).append("\">Unsubscribe</a>");
        }
        end.append("<br><br>").append(escape(sender()));
        return "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<meta name=\"x-apple-disable-message-reformatting\"><title>" + escape(subject) + "</title></head>"
                + "<body style=\"margin:0;padding:0;background:" + look.page() + ";-webkit-text-size-adjust:100%\">"
                + "<div style=\"display:none;max-height:0;overflow:hidden;opacity:0\">" + escape(previewText == null ? "" : previewText) + "</div>"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"background:" + look.page() + "\"><tr><td align=\"center\" style=\"padding:24px 12px\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"max-width:560px;background:" + look.card()
                + ";border-radius:12px;font-family:Inter,Helvetica,Arial,sans-serif;overflow-wrap:anywhere;word-break:break-word\">"
                + "<tr><td style=\"padding:28px 32px 20px;font-size:20px;font-weight:800\">" + wordmark + "</td></tr>" + rows
                + "<tr><td style=\"padding:8px 32px 28px;font-size:13px;line-height:1.6;color:" + look.soft() + "\">" + end + "</td></tr>"
                + "</table></td></tr></table></body></html>";
    }

    private String footer(Footer footer) {
        String text = "--\n" + footer.reason() + "\nChoose your emails: " + footer.preferencesUrl() + "\n";
        if (footer.unsubscribeUrl() != null) text += "Unsubscribe: " + footer.unsubscribeUrl() + "\n";
        return text + "\n" + sender() + "\n";
    }

    /** "SquadUp, 1 Example Street, Town. Questions? help@..." */
    private String sender() {
        String who = settings.postalAddress() == null ? settings.getFromName() : settings.getFromName() + ", " + settings.postalAddress();
        return settings.supportContact() == null ? who : who + ". Questions? " + settings.supportContact();
    }

    /** The escaped text, with its bold, italic and links put back. A link can only lead to a website. */
    private static String inline(String words, Palette look) {
        String html = escape(words);
        html = LINK.matcher(html).replaceAll(found -> Matcher.quoteReplacement("<a href=\"" + found.group(2) + "\" style=\"color:" + look.link() + "\">" + found.group(1) + "</a>"));
        html = BOLD.matcher(html).replaceAll("<strong>$1</strong>");
        html = ITALIC.matcher(html).replaceAll("<em>$1</em>");
        return html.replace("\n", "<br>");
    }

    private static String plain(String words) {
        String text = LINK.matcher(words).replaceAll("$1 ($2)");
        return ITALIC.matcher(BOLD.matcher(text).replaceAll("$1")).replaceAll("$1");
    }

    private static String escape(String text) {
        return HtmlUtils.htmlEscape(text == null ? "" : text, "UTF-8");
    }
}
