package com.mcserver.discordbot.game.unlock;

import java.util.Locale;
import java.util.regex.Pattern;

/** What unlocks on which day. Pure. */
public final class Unlocks {

    /** What is locked at first, in the order it is shown. */
    public enum Stage {
        IRON("Iron gear", 1), DIAMOND("Diamond gear", 3), NETHERITE("Netherite gear", 7), ELYTRA("The elytra", 10), NETHER("The Nether", 1), END("The End", 1);

        public final String label;
        /** The day it unlocks unless somebody chose another. */
        public final int usual;

        Stage(String label, int usual) {
            this.label = label;
            this.usual = usual;
        }

        public String key() {
            return "unlocks." + name().toLowerCase(Locale.ROOT) + "-day";
        }
    }

    private static final Pattern GEAR = Pattern.compile("(IRON|DIAMOND|NETHERITE)_(HELMET|CHESTPLATE|LEGGINGS|BOOTS|SWORD|PICKAXE|AXE|SHOVEL|HOE|SPEAR)");
    static final long DAY_SECONDS = 24 * 60 * 60;
    static final long DAY_TICKS = 24000;

    private Unlocks() { }

    /** The stage an item belongs to, by the name of its material, or null when it is never locked. */
    public static Stage of(String material) {
        if (material.equals("ELYTRA")) return Stage.ELYTRA;
        var m = GEAR.matcher(material);
        return m.matches() ? Stage.valueOf(m.group(1)) : null;
    }

    /** The first day is day 1. */
    public static long day(long passed, long length) {
        return 1 + Math.max(0, passed) / length;
    }

    /** @param needed 0 means never */
    public static boolean open(long needed, long day) {
        return needed > 0 && day >= needed;
    }

    /** How much of the wait is left, in the unit of {@code passed}. */
    public static long left(long needed, long passed, long length) {
        return Math.max(0, (needed - 1) * length - Math.max(0, passed));
    }
}
