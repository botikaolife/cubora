package com.mcserver.discordbot.game.troll;

import java.util.Locale;

/** What {@code /troll} can do. Each has its own switch, {@code troll.<word>}. None of them hurts, breaks or takes anything. */
public enum Prank {
    SOUND("A scary sound behind their back", "CREEPER_HEAD"),
    SONG("A little song only they hear", "NOTE_BLOCK"),
    LAG("Ten seconds of fake lag", "COBWEB"),
    BOOM("An explosion that isn't one", "TNT"),
    BAN("A fake ban, then \"just kidding\"", "BARRIER"),
    SPIN("Their view spins round", "COMPASS"),
    CHICKENS("It rains chickens", "EGG"),
    VANISH("Their things are gone for a few seconds", "CHEST");

    private final String description;
    private final String icon;

    Prank(String description, String icon) {
        this.description = description;
        this.icon = icon;
    }

    public String word() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String key() {
        return "troll." + word();
    }

    public String description() {
        return description;
    }

    public String icon() {
        return icon;
    }

    public static Prank find(String word) {
        for (Prank p : values()) if (p.word().equalsIgnoreCase(word)) return p;
        return null;
    }
}
