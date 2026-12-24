package com.mcserver.discordbot.game.admin;

import java.util.List;
import java.util.Locale;

/** Pure parsing for the admin utility commands, so it is unit tested without a server. */
public final class AdminRules {

    /** Every command of the {@code adminutils} module; each also has its own on/off setting {@code adminutils.<name>}. */
    public static final List<String> COMMANDS = List.of(
            "fly", "gamemode", "heal", "feed", "god", "speed", "repair", "hat", "workbench", "anvil", "enderchest",
            "invsee", "near", "tpto", "tphere", "sky");

    public static final int MAX_SPEED = 10;

    private AdminRules() { }

    /** A game mode name ({@code SURVIVAL}, {@code CREATIVE}, {@code ADVENTURE}, {@code SPECTATOR}) or null. */
    public static String gameMode(String raw) {
        if (raw == null) return null;
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "0", "s", "survival" -> "SURVIVAL";
            case "1", "c", "creative" -> "CREATIVE";
            case "2", "a", "adventure" -> "ADVENTURE";
            case "3", "sp", "spectator" -> "SPECTATOR";
            default -> null;
        };
    }

    /**
     * The Bukkit speed for {@code /speed <1-10>}: n / 10, so 2 is the normal walking speed and 1 the normal flying
     * speed. Null for anything outside 1..{@value #MAX_SPEED}.
     */
    public static Float speed(String raw) {
        if (raw == null) return null;
        try {
            int n = Integer.parseInt(raw.trim());
            if (n < 1 || n > MAX_SPEED) return null;
            return n / 10f;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The setting key that switches one command of the module. */
    public static String key(String command) {
        return "adminutils." + command;
    }

    /** The permission for using a command on someone else. */
    public static String othersPermission(String command) {
        return "minecord.adminutils." + command + ".others";
    }

    public static String permission(String command) {
        return "minecord.adminutils." + command;
    }
}
