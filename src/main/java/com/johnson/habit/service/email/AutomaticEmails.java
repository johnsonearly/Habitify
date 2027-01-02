package com.johnson.habit.service.email;

import com.johnson.habit.entity.Habit;
import com.johnson.habit.entity.enums.Achievement;
import com.johnson.habit.entity.enums.AvatarItem;
import com.johnson.habit.entity.enums.EmailKind;
import com.johnson.habit.entity.enums.Lane;
import com.johnson.habit.service.LiveEvents;
import com.johnson.habit.service.email.EmailContent.Block;
import com.johnson.habit.service.email.EmailContent.Look;
import com.johnson.habit.service.email.EmailService.Draft;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** What the emails SquadUp sends by itself say. Short, one thing each, and never a word about what somebody missed. */
@Component
@RequiredArgsConstructor
public class AutomaticEmails {
    /** The avatar's stages, the same names as on the website (src/components/event/themes.ts). */
    private static final List<String> STAGES = List.of("Rookie", "Getting started", "Grinder", "Locked in", "Legend");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH);
    private static final String HUSS_PICTURE = "Huss, a small green cube with a flame on its head";
    /** Each says the same thing, so it doesn't become wallpaper. */
    private static final List<String> REMINDERS = List.of("Your mission is waiting.", "Time to show up for today's habit.", "One small action still counts.");

    private static final String SMALL_VERSION = " (small version: ";

    private final EmailLinks links;

    /* ---------- The account ---------- */

    /** Only about the account itself. Nothing in here advertises anything, so it may go to everyone who signs up. */
    public Draft welcome(UUID userId, String confirmUrl) {
        List<Block> blocks = new ArrayList<>(List.of(
                Block.heading("Your journey starts here"),
                Block.paragraph("Hi {name}, your SquadUp account is ready.")));
        if (confirmUrl != null) {
            blocks.add(Block.paragraph("Is this your email address? Confirm it, so you can always get back into your account."));
            blocks.add(Block.button("Confirm my address", confirmUrl));
            blocks.add(Block.paragraph("The link works for " + AccountLinks.CONFIRM_FOR.toDays() + " days. Not you? Then you don't have to do anything."));
            blocks.add(new Block(EmailContent.Type.DIVIDER, null, null));
        }
        blocks.add(Block.paragraph("Start with something small enough to do on a busy day. If you miss a day, pick it back up: nothing you did is lost."));
        if (confirmUrl == null) blocks.add(Block.button("Go to SquadUp", links.to("/dashboard")));
        else blocks.add(Block.paragraph("[Go to SquadUp](" + links.to("/dashboard") + ")"));
        return new Draft(EmailKind.WELCOME, "welcome:" + userId, "Welcome to SquadUp. Your journey starts here.",
                "Your account is ready.", new EmailContent(Look.SQUADUP, blocks), AccountLinks.CONFIRM_FOR);
    }

    public Draft confirmation(String url) {
        return account(EmailKind.EMAIL_CONFIRMATION, "Confirm your email address", "One tap and it's done.", AccountLinks.CONFIRM_FOR,
                Block.heading("Confirm your address"),
                Block.paragraph("Hi {name}, tap the button to show that this address is yours. Then you can always get back into your account."),
                Block.button("Confirm my address", url),
                Block.paragraph("The link works for " + AccountLinks.CONFIRM_FOR.toDays() + " days. If you didn't ask for this, you can ignore it."));
    }

    public Draft passwordReset(String username, String url) {
        // A username is something people type, too. One that looks like a web address is left out.
        String whose = plain(username).equals(username) ? " for **" + username + "**" : "";
        return account(EmailKind.PASSWORD_RESET, "Set a new password", "The link works for an hour.", AccountLinks.RESET_FOR,
                Block.heading("Set a new password"),
                Block.paragraph("Hi {name}, someone asked for a new password" + whose + ". If that was you, pick one here:"),
                Block.button("Set a new password", url),
                Block.paragraph("The link works once, for an hour. If it wasn't you, ignore this email: your password stays as it is."));
    }

    public Draft useGoogle() {
        return account(EmailKind.PASSWORD_RESET, "Signing in to SquadUp", "Your account uses Google.", AccountLinks.RESET_FOR,
                Block.heading("You sign in with Google"),
                Block.paragraph("Hi {name}, someone asked for a new password for your account. It doesn't have one, because you made it with Google. Choose “Continue with Google” to get in."),
                Block.button("Go to sign in", links.to("/signin")),
                Block.paragraph("If it wasn't you, you can ignore this email."));
    }

    public Draft changed(AccountChanged.What what) {
        return switch (what) {
            case PASSWORD_CHANGED -> account(EmailKind.SECURITY_NOTICE, "Your password was changed", "If that was you, you're all set.", Duration.ofDays(2),
                    Block.heading("Your password was changed"),
                    Block.paragraph("Hi {name}, your SquadUp password is new, and other devices have to sign in again. If that was you, you're all set."),
                    Block.paragraph("**If it wasn't you,** set another password right away:"),
                    Block.button("Set a new password", links.to("/forgot-password")));
            case GOOGLE_CONNECTED -> account(EmailKind.SECURITY_NOTICE, "Google is connected to your account", "You can use it to sign in.", Duration.ofDays(2),
                    Block.heading("Google is connected"),
                    Block.paragraph("Hi {name}, from now on you can sign in to SquadUp with a Google account, too. If that was you, you're all set."),
                    Block.paragraph("**If it wasn't you,** someone else was in your account. Set a new password, and reply to this email so we can help."),
                    Block.button("Set a new password", links.to("/forgot-password")));
        };
    }

    private static Draft account(EmailKind kind, String subject, String preview, Duration usefulFor, Block... blocks) {
        return new Draft(kind, kind.name().toLowerCase(Locale.ROOT) + ":" + UUID.randomUUID(), subject, preview, new EmailContent(Look.SQUADUP, List.of(blocks)), usefulFor);
    }

    /* ---------- Habits ---------- */

    public Draft reminder(UUID userId, LocalDate today, List<Habit> open) {
        return reminder("reminder:" + userId + ":" + today, (int) (today.toEpochDay() % REMINDERS.size()), open.stream().map(AutomaticEmails::describe).toList());
    }

    Draft reminder(String key, int variant, List<String> habits) {
        String subject = REMINDERS.get(variant);
        List<Block> blocks = new ArrayList<>(List.of(Block.heading(subject), Block.paragraph("Hi {name}, this is what you planned for today:"), Block.list(habits)));
        if (habits.stream().anyMatch(habit -> habit.contains(SMALL_VERSION))) blocks.add(Block.paragraph("Difficult day? The small version counts."));
        blocks.add(Block.button("Check in", links.to("/dashboard")));
        // The habit itself isn't in the subject, which others can see on a locked phone.
        return new Draft(EmailKind.HABIT_REMINDER, key, subject, "Ready when you are.", new EmailContent(Look.SQUADUP, blocks), Duration.ofHours(2));
    }

    private static String describe(Habit habit) {
        String title = plain(habit.getTitle());
        return habit.getMinimumAction() == null || habit.getMinimumAction().isBlank() ? title : title + SMALL_VERSION + plain(habit.getMinimumAction()) + ")";
    }

    /** @param ahead sessions planned for the new week. Habits aren't named: numbers are enough. */
    public Draft weeklyProgress(String key, int sessions, int planned, int days, int ahead) {
        List<String> facts = new ArrayList<>();
        facts.add("Sessions done: **" + sessions + "**" + (planned > 0 ? " of " + planned + " planned" : ""));
        if (planned > 0) facts.add("Consistency: **" + Math.round(100f * sessions / planned) + "%**");
        facts.add("Days you showed up: **" + days + "**");
        List<Block> blocks = new ArrayList<>(List.of(Block.heading("Your week"),
                Block.paragraph(sessions > 0 ? "Hi {name}, this is what you did last week:" : "Hi {name}, last week was a quiet one. That happens, and everything you did before is still yours."),
                Block.list(facts)));
        if (ahead > 0) blocks.add(Block.paragraph("**This week:** " + ahead + (ahead == 1 ? " session" : " sessions") + " planned. One small action still counts."));
        blocks.add(Block.button("Look back on my week", links.to("/review")));
        return new Draft(EmailKind.WEEKLY_PROGRESS, key, "Your week in SquadUp", "What you did, and what's next.", new EmailContent(Look.SQUADUP, blocks), Duration.ofHours(20));
    }

    public Draft achievements(String key, List<Achievement> earned) {
        boolean one = earned.size() == 1;
        return new Draft(EmailKind.ACHIEVEMENT, key, one ? "You earned “" + earned.getFirst().getTitle() + "”" : "You earned " + earned.size() + " achievements", "It stays on your profile.",
                new EmailContent(Look.SQUADUP, List.of(Block.heading(one ? earned.getFirst().getTitle() : "New on your profile"),
                        Block.paragraph("{name}, you showed up for " + (one ? "this" : "these") + ":"),
                        Block.list(earned.stream().map(achievement -> "**" + achievement.getTitle() + ":** " + achievement.getCondition()).toList()),
                        Block.button("See my achievements", links.to("/profile")))), Duration.ofHours(20));
    }

    /** No names of who did what: the squad page shows what each of them chose to share. */
    public Draft squadGoal(String key, String squad, int sessions) {
        return new Draft(EmailKind.SQUAD_GOAL, key, "Your squad reached its weekly goal", "Together.",
                new EmailContent(Look.SQUADUP, List.of(Block.heading("You did it together"),
                        Block.paragraph("{name}, **" + plain(squad) + "** reached its goal: " + sessions + " sessions in one week. Nice work, everyone."),
                        Block.button("Go to my squad", links.to("/squad")))), Duration.ofHours(11));
    }

    /** What people type themselves isn't formatting, and can't lead anywhere: mail programs turn anything like an address into a link. */
    private static String plain(String text) {
        return text == null ? "" : text.replaceAll("\\S+\\.\\p{L}{2,}\\S*|\\S*://\\S*", "…").replaceAll("[*\\[\\]\\n]", " ").strip();
    }

    /* ---------- The event ---------- */

    public Draft joined(UUID userId, String eventId, LiveEvents.Definition event, Lane lane, int target, LocalDate today) {
        boolean waiting = today.isBefore(event.getStartsOn());
        return event(EmailKind.EVENT_JOINED, "event-joined:" + eventId + ":" + userId, waiting ? "You're in. " + event.getName() + " starts " + DAY.format(event.getStartsOn()) : "You're in " + event.getName(),
                "Your character is ready.", eventId, "Go to my character", 1,
                Block.heading(waiting ? "Your spot is saved" : "You're in"),
                Block.paragraph("Yo {name}! You're playing in **" + laneName(lane) + "**, and you start as a **" + STAGES.getFirst() + "**."),
                Block.list(List.of("Show up for your habit, and your character grows", "Show up on **" + target + " days** and you're a " + STAGES.getLast(),
                        "It runs from " + DAY.format(event.getStartsOn()) + " to " + DAY.format(event.endsOn()))));
    }

    public Draft startingSoon(String key, String eventId, LiveEvents.Definition event) {
        return event(EmailKind.EVENT_STARTING_SOON, key, event.getName() + " starts tomorrow", "Your character is warming up.", eventId, "See my character", 1,
                Block.heading("Tomorrow, we play"),
                Block.paragraph("{name}, the gates open tomorrow. One habit, one mission. That's all you bring."));
    }

    public Draft started(String key, String eventId, LiveEvents.Definition event) {
        return event(EmailKind.EVENT_STARTED, key, "HUSS! HUSS! HUSS! The game is on", "Your first quest is waiting.", eventId, "Start my first quest", 1,
                Block.heading("The game is on"),
                Block.paragraph("{name}, " + event.getName() + " has started. Do your habit today and your first quest is done."));
    }

    public Draft halfway(String key, String eventId, int done, int target) {
        return event(EmailKind.EVENT_MILESTONE, key, "Halfway there", "You opened the halfway chest.", eventId, "Keep going", 0,
                Block.heading("Halfway there"),
                Block.paragraph("{name}, you showed up on **" + done + " of " + target + " days**. That's half the way, and the chest is yours."));
    }

    public Draft finished(String key, String eventId, LiveEvents.Definition event, int done) {
        return event(EmailKind.EVENT_MILESTONE, key, "You completed " + event.getName(), "The badge is yours.", eventId, "See my character", STAGES.size(),
                Block.heading("You did it"),
                Block.paragraph("{name}, you showed up on **" + done + " days**. Your character is a **" + STAGES.getLast() + "**, and the badge stays on your profile."));
    }

    public Draft evolved(String key, String eventId, int stage, Integer daysToNext) {
        List<String> items = Arrays.stream(AvatarItem.values()).filter(item -> item.stage() == stage).map(AutomaticEmails::words).toList();
        List<Block> blocks = new ArrayList<>(List.of(Block.heading(STAGES.get(stage - 1)),
                Block.paragraph("{name}, your character evolved. You showed up for it, one day at a time."),
                Block.paragraph("**New in your wardrobe:** " + String.join(", ", items) + ".")));
        if (daysToNext != null) blocks.add(Block.paragraph("Next up: **" + STAGES.get(stage) + "**, in " + days(daysToNext) + " of showing up."));
        return event(EmailKind.AVATAR_REWARD, key, "Your character evolved: " + STAGES.get(stage - 1), "There's something new in your wardrobe.", eventId,
                "See my character", stage, blocks.toArray(Block[]::new));
    }

    public Draft almostThere(String key, String eventId, LiveEvents.Definition event, int left) {
        return event(EmailKind.EVENT_FINISH_NEAR, key, days(left) + " to go", "You can see the finish from here.", eventId, "Go to my quests", 0,
                Block.heading(days(left) + " to go"),
                Block.paragraph("{name}, " + days(left) + " of showing up and " + event.getName() + " is complete. Small versions count."));
    }

    /** @param rank null without one */
    public Draft results(String key, String eventId, LiveEvents.Definition event, int done, int stage, Lane lane, Integer rank, boolean completed,
                         List<String> achievements) {
        List<String> facts = new ArrayList<>(List.of("Days you showed up: **" + done + "**", "Your character: **" + STAGES.get(stage - 1) + "**"));
        if (rank != null) facts.add("Your place in " + laneName(lane) + ": **#" + rank + "**");
        if (!achievements.isEmpty()) facts.add("Achievements: **" + String.join(", ", achievements) + "**");
        if (completed) facts.add("The **" + event.getName() + "** badge is on your profile");
        return event(EmailKind.EVENT_RESULTS, key, "That's a wrap. Your " + event.getName() + " results", "The music stopped. The habits don't have to.", eventId,
                "See my results", stage,
                Block.heading("That's a wrap"),
                Block.paragraph("{name}, this is how you played:"),
                Block.list(facts),
                Block.paragraph("The event is over. Your habits don't need one: any day is a good day to show up."));
    }

    /**
     * @param percent  of their planned sessions in that week, null when nothing was planned
     * @param quests   completed in that week
     * @param rank     null without one
     * @param toNext   days until the next stage, null for the last one
     * @param achievements reached in that week
     */
    public record Week(int number, int stage, int daysShownUp, int sessions, int planned, Integer percent, int quests, Integer rank, Integer toNext,
                       int done, int target, List<String> achievements) {
    }

    public Draft weekly(String key, String eventId, LiveEvents.Definition event, Lane lane, Week week) {
        List<String> facts = new ArrayList<>();
        facts.add("Sessions done: **" + week.sessions() + "**" + (week.planned() > 0 ? " of " + week.planned() + " planned" : ""));
        if (week.percent() != null) facts.add("Consistency: **" + week.percent() + "%**");
        facts.add("Days you showed up: **" + week.daysShownUp() + "**");
        facts.add("Quests completed: **" + week.quests() + "**");
        if (!week.achievements().isEmpty()) facts.add("Achievements unlocked: **" + String.join(", ", week.achievements()) + "**");
        if (week.rank() != null) facts.add("Your place in " + laneName(lane) + ": **#" + week.rank() + "**");
        List<String> next = new ArrayList<>();
        if (week.toNext() != null) next.add(days(week.toNext()) + " until you're **" + STAGES.get(week.stage()) + "**");
        int half = (week.target() + 1) / 2;
        if (week.done() < half) next.add(days(half - week.done()) + " until the halfway chest");
        else if (week.done() < week.target()) next.add(days(week.target() - week.done()) + " until the finish");

        List<Block> blocks = new ArrayList<>(List.of(Block.heading("Your week " + week.number()),
                Block.paragraph(week.sessions() > 0 ? "{name}, your character is at **" + STAGES.get(week.stage() - 1) + "**. Here's what you built this week:"
                        : "{name}, your character is at **" + STAGES.get(week.stage() - 1) + "**. A quiet week is fine: everything you have is still yours."),
                Block.list(facts)));
        if (!next.isEmpty()) {
            blocks.add(Block.paragraph("**Coming up**"));
            blocks.add(Block.list(next));
        }
        return event(EmailKind.WEEKLY_SUMMARY, key, "Your week " + week.number() + " in " + event.getName(), "What you built, and what's next.", eventId,
                "Go to my quests", week.stage(), blocks.toArray(Block[]::new));
    }

    /** @param stage whose picture is on top: a character at that stage, or 0 for Huss */
    private Draft event(EmailKind kind, String key, String subject, String preview, String eventId, String button, int stage, Block... blocks) {
        List<Block> all = new ArrayList<>();
        all.add(stage == 0 ? Block.image(HUSS_PICTURE, links.to("/email/huss.png"))
                : Block.image("A character from town: " + STAGES.get(stage - 1), links.to("/email/stage-" + stage + ".png")));
        all.addAll(List.of(blocks));
        all.add(Block.button(button, links.to("/events/" + eventId)));
        return new Draft(kind, key, subject, preview, new EmailContent(Look.HUSS, all), Duration.ofHours(20));
    }

    static String laneName(Lane lane) {
        return switch (lane) {
            case FITNESS -> "Fitness & health";
            case LEARNING -> "Learning & education";
            case PRODUCTIVITY -> "Productivity";
            case GROWTH -> "Personal development";
            case WELLNESS -> "Wellness";
        };
    }

    /** HIGH_TOPS as "High tops" */
    private static String words(Enum<?> name) {
        String text = name.name().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String days(int n) {
        return n + (n == 1 ? " day" : " days");
    }
}
