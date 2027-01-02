package com.johnson.habit.entity.enums;

/**
 * Every kind of email, and which of someone's choices decides whether they get it (EmailPreference). How each group is
 * treated under Canada's anti-spam law, and why, is in docs/EMAIL.md.
 */
public enum EmailKind {
    WELCOME(Group.ACCOUNT),
    EMAIL_CONFIRMATION(Group.ACCOUNT),
    PASSWORD_RESET(Group.ACCOUNT),
    SECURITY_NOTICE(Group.ACCOUNT),
    HABIT_REMINDER(Group.REMINDERS),
    /** Their week in an event. */
    WEEKLY_SUMMARY(Group.SUMMARY),
    /** Their week outside of one. */
    WEEKLY_PROGRESS(Group.SUMMARY),
    EVENT_JOINED(Group.EVENT),
    EVENT_STARTING_SOON(Group.EVENT),
    EVENT_STARTED(Group.EVENT),
    EVENT_RESULTS(Group.EVENT),
    AVATAR_REWARD(Group.ACHIEVEMENTS),
    EVENT_MILESTONE(Group.ACHIEVEMENTS),
    EVENT_FINISH_NEAR(Group.ACHIEVEMENTS),
    ACHIEVEMENT(Group.ACHIEVEMENTS),
    SQUAD_GOAL(Group.SQUAD),
    /** An admin's own look at one of the others. */
    TEST(Group.ACCOUNT),
    /** Isn't made any more. Only here so that old rows can still be read. */
    NEWSLETTER(Group.NEWS);

    public enum Group {
        ACCOUNT, REMINDERS, EVENT, SUMMARY, ACHIEVEMENTS, SQUAD,
        /** Newsletters, which SquadUp no longer has. Old consent is kept under this name. */
        NEWS;

        /**
         * These invite people back instead of answering something they asked for, so they are treated as commercial: only with
         * express consent, to an address its owner confirmed, and with a postal address at the bottom.
         */
        public boolean isCommercial() {
            return this == ACHIEVEMENTS || this == SQUAD;
        }

        /** Something people decide about themselves. */
        public boolean isOptional() {
            return this != ACCOUNT && this != NEWS;
        }
    }

    private final Group group;

    EmailKind(Group group) {
        this.group = group;
    }

    public Group group() {
        return group;
    }

    /** Someone can't get into their account, or has to know what happened to it. Nothing switches these off. */
    public boolean isEssential() {
        return this == EMAIL_CONFIRMATION || this == PASSWORD_RESET || this == SECURITY_NOTICE;
    }

    /** Whether an admin can switch it off for everyone. */
    public boolean canBeSwitched() {
        return !isEssential() && this != TEST && this != NEWSLETTER;
    }
}
