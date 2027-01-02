package com.johnson.habit.entity.enums;

/**
 * Everything an avatar can wear, and what it takes. What an item looks like is up to the website
 * (src/components/event/art/avatar.ts). Nothing here can be bought, and nothing is ever taken away for missing a day.
 */
public enum AvatarItem {
    /** The first one is what avatars from before there was a choice have. */
    BODY_MALE(Slot.BODY), BODY_FEMALE(Slot.BODY),

    SKIN_1(Slot.SKIN), SKIN_2(Slot.SKIN), SKIN_3(Slot.SKIN), SKIN_4(Slot.SKIN), SKIN_5(Slot.SKIN), SKIN_6(Slot.SKIN),

    HAIR_SHORT(Slot.HAIR), HAIR_AFRO(Slot.HAIR), HAIR_BUN(Slot.HAIR), HAIR_LONG(Slot.HAIR), HAIR_LOCS(Slot.HAIR),
    HAIR_SCARF(Slot.HAIR), HAIR_PONYTAIL(Slot.HAIR), HAIR_BRAIDS(Slot.HAIR), HAIR_PUFFS(Slot.HAIR),

    COLOR_BLACK(Slot.HAIR_COLOR), COLOR_BROWN(Slot.HAIR_COLOR), COLOR_COPPER(Slot.HAIR_COLOR),
    COLOR_BLOND(Slot.HAIR_COLOR), COLOR_PINK(Slot.HAIR_COLOR), COLOR_BLUE(Slot.HAIR_COLOR),

    TEE_GREEN(Slot.OUTFIT), TEE_CORAL(Slot.OUTFIT), TEE_SKY(Slot.OUTFIT),
    HOODIE(Slot.OUTFIT, 2), VARSITY(Slot.OUTFIT, 3), NIGHT_SUIT(Slot.OUTFIT, 4), LEGEND_ARMOUR(Slot.OUTFIT, 5),

    SNEAKERS(Slot.SHOES, 2), HIGH_TOPS(Slot.SHOES, 3), RUNNERS(Slot.SHOES, EventAchievement.FIRST_FIVE),
    GOLD_BOOTS(Slot.SHOES, 5),

    CAP(Slot.HAT, 3), HEADBAND(Slot.HAT, EventAchievement.BACK_ON_TRACK), FLAME_CROWN(Slot.HAT, 5),

    ROUND_GLASSES(Slot.GLASSES, 2), SHADES(Slot.GLASSES, 4),

    BACKPACK(Slot.EXTRA, EventAchievement.SEVEN_DAYS), HEADPHONES(Slot.EXTRA, 4),
    MEDAL(Slot.EXTRA, EventAchievement.CONSISTENCY_BUILDER), CAPE(Slot.EXTRA, 5),

    FLEX(Slot.POSE, 3), CELEBRATE(Slot.POSE, 5),

    PARK(Slot.BACKDROP, 2), ROOFTOP(Slot.BACKDROP, 4), MAIN_STAGE(Slot.BACKDROP, 5),

    GLOW(Slot.AURA, 4), FLAMES(Slot.AURA, 5), STARDUST(Slot.AURA, EventAchievement.MONTH_OF_SHOWING_UP);

    public enum Slot {
        BODY, SKIN, HAIR, HAIR_COLOR, OUTFIT, SHOES, HAT, GLASSES, EXTRA, POSE, BACKDROP, AURA;

        /** The others can be left empty. */
        public boolean isRequired() {
            return this == BODY || this == SKIN || this == HAIR || this == HAIR_COLOR || this == OUTFIT;
        }
    }

    private final Slot slot;
    /** The evolution stage it comes with, 1 for what everyone has. 0 when it takes an achievement. */
    private final int stage;
    private final EventAchievement achievement;

    AvatarItem(Slot slot) {
        this(slot, 1);
    }

    AvatarItem(Slot slot, int stage) {
        this.slot = slot;
        this.stage = stage;
        this.achievement = null;
    }

    AvatarItem(Slot slot, EventAchievement achievement) {
        this.slot = slot;
        this.stage = 0;
        this.achievement = achievement;
    }

    public Slot slot() {
        return slot;
    }

    public int stage() {
        return stage;
    }

    public EventAchievement achievement() {
        return achievement;
    }
}
