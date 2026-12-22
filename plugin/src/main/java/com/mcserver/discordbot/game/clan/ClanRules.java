package com.mcserver.discordbot.game.clan;

import java.util.regex.Pattern;

/** Pure rules of clans: names, tags, levels and what a level gives. */
public final class ClanRules {

    /** XP for level 2; level n starts at {@code (n - 1)^2} times this. */
    public static final long STEP = 100;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{3,16}");
    private static final Pattern TAG = Pattern.compile("[A-Za-z0-9]{2,5}");
    public static final int MAX_DESCRIPTION = 80;

    private ClanRules() { }

    public static boolean validName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    public static boolean validTag(String tag) {
        return tag != null && TAG.matcher(tag).matches();
    }

    /** The tag a clan gets when its founder gives none: the first letters of its name. Null when the name has too few. */
    public static String defaultTag(String name) {
        String letters = name.replaceAll("[^A-Za-z0-9]", "");
        return letters.length() < 2 ? null : letters.substring(0, Math.min(4, letters.length())).toUpperCase(java.util.Locale.ROOT);
    }

    public static int level(long xp, long maxLevel) {
        return (int) Math.min(maxLevel, 1 + (long) Math.sqrt((double) Math.max(0, xp) / STEP));
    }

    /** The XP at which {@code level} starts. */
    public static long startOf(int level) {
        return (level - 1L) * (level - 1L) * STEP;
    }

    /** Players a clan has room for: the base, and {@code perLevel} more for every level above the first. */
    public static long members(long base, long perLevel, int level) {
        return base + perLevel * (level - 1);
    }

    /** Homes a clan may set: the base, and one more for every {@code every} levels (0 = never). None when the base is 0. */
    public static long homes(long base, long every, int level) {
        return base == 0 ? 0 : base + (every == 0 ? 0 : (level - 1) / every);
    }
}
