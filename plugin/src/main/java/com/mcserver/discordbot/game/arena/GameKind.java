package com.mcserver.discordbot.game.arena;

import java.util.Locale;

/** The games an arena can be made for. Each has its own switch, {@code arenas.<id>}. Pure. */
public enum GameKind {
    DUEL("Duel", 2, 2, 300, "IRON_SWORD", "One against one. The last one standing wins."),
    FFA("Free-for-all", 2, 16, 600, "BOW", "Everyone against everyone. The last one standing wins."),
    SUMO("Sumo", 2, 8, 180, "SLIME_BALL", "Push the others off. Hits do no damage."),
    SPLEEF("Spleef", 2, 16, 600, "DIAMOND_SHOVEL", "Hit the floor to remove it. Don't fall."),
    TNTRUN("TNT Run", 2, 16, 600, "TNT", "The floor disappears where you walk. Keep moving."),
    PARKOUR("Parkour", 1, 16, 600, "FEATHER", "Reach the finish. Falling takes you to your last checkpoint."),
    HIDESEEK("Hide-and-Seek", 2, 24, 300, "ENDER_EYE", "Hide before the seekers come. Who is found joins them.");

    public final String label;
    public final int min;
    public final int max;
    /** Seconds a match lasts at most, unless the arena says otherwise. */
    public final int seconds;
    public final String icon;
    public final String how;

    GameKind(String label, int min, int max, int seconds, String icon, String how) {
        this.label = label;
        this.min = min;
        this.max = max;
        this.seconds = seconds;
        this.icon = icon;
        this.how = how;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String settingKey() {
        return "arenas." + id();
    }

    /** Players hurt each other here, with the arena's kit. */
    public boolean fights() {
        return this == DUEL || this == FFA;
    }

    /** The game takes its floor away. */
    public boolean breaksFloor() {
        return this == SPLEEF || this == TNTRUN;
    }

    /** Dropping below the arena's out height counts. */
    public boolean falls() {
        return this == SUMO || this == PARKOUR || breaksFloor();
    }

    /** The game called this, by id or label, any case; null when there is none. */
    public static GameKind find(String text) {
        if (text == null) return null;
        String wanted = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        for (GameKind k : values()) {
            if (k.id().equals(wanted) || k.label.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "").equals(wanted)) return k;
        }
        return wanted.equals("duels") ? DUEL : null;
    }
}
