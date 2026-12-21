package com.mcserver.discordbot.game.mod;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The decisions {@link ModListener} makes, with no Bukkit types so they can be unit tested: which typed commands a
 * muted player may not use, which commands a frozen player may still use, which movement a freeze stops, and how
 * often a player is told about it.
 */
public final class ModRules {

    /** Commands that send a message to someone else, so a muted player must not use them (vanilla and common aliases). */
    public static final List<String> DEFAULT_MUTED_BLOCKED = List.of(
            "msg", "tell", "w", "whisper", "r", "reply", "me", "teammsg", "tm", "mail", "pm", "t");

    /** Commands a frozen player may still use. */
    public static final List<String> DEFAULT_FROZEN_ALLOWED = List.of("help");

    /** Smallest gap between two "you are frozen" messages to the same player. */
    public static final long NOTICE_GAP_MILLIS = 3_000;

    private ModRules() { }

    /**
     * The command a chat line runs: lower case, without the leading slash and without a {@code namespace:} prefix, so
     * {@code /Minecraft:MSG hi} and {@code /msg hi} are the same command. Empty when the line holds no command name.
     */
    public static String commandLabel(String message) {
        if (message == null) return "";
        String s = message.strip();
        while (s.startsWith("/")) s = s.substring(1).stripLeading();
        int space = s.indexOf(' ');
        if (space >= 0) s = s.substring(0, space);
        int colon = s.indexOf(':');
        if (colon >= 0) s = s.substring(colon + 1);
        return s.toLowerCase(Locale.ROOT);
    }

    /** A configured command list as a set: lower case, no slash, no namespace, blanks dropped. Null is an empty list. */
    public static Set<String> normalize(Collection<String> configured) {
        Set<String> out = new HashSet<>();
        if (configured == null) return out;
        for (String raw : configured) {
            String label = commandLabel(raw);
            if (!label.isEmpty()) out.add(label);
        }
        return out;
    }

    /** True when the typed line runs one of the listed commands. */
    public static boolean listed(String message, Collection<String> configured) {
        String label = commandLabel(message);
        return !label.isEmpty() && normalize(configured).contains(label);
    }

    /** True when a muted player may not run this line. */
    public static boolean mutedBlocks(String message, Collection<String> blockedWhileMuted) {
        return listed(message, blockedWhileMuted);
    }

    /**
     * True when a frozen player may not run this line: every command is refused except the allowed ones. A line with
     * no command name is not a command, so it is not refused here.
     */
    public static boolean frozenBlocks(String message, Collection<String> allowedWhileFrozen) {
        return !commandLabel(message).isEmpty() && !listed(message, allowedWhileFrozen);
    }

    /**
     * True when a freeze stops this move: the player would leave the block column they stand in, or go up. Falling,
     * turning the head and moving inside the block are allowed, so a player frozen in mid-air still lands.
     */
    public static boolean freezeBlocksMove(double fromX, double fromY, double fromZ, double toX, double toY, double toZ) {
        if (Math.floor(fromX) != Math.floor(toX) || Math.floor(fromZ) != Math.floor(toZ)) return true;
        return toY > fromY + 1e-9;
    }

    /** Remembers when each player was last told something, so a held key does not flood their chat. */
    public static final class Throttle {
        private final Map<UUID, Long> last = new HashMap<>();
        private final long gapMillis;

        public Throttle(long gapMillis) {
            this.gapMillis = gapMillis;
        }

        /** True (and records {@code nowMillis}) when the player may be told now. */
        public synchronized boolean ready(UUID player, long nowMillis) {
            Long before = last.get(player);
            if (before != null && nowMillis - before < gapMillis && nowMillis >= before) return false;
            last.put(player, nowMillis);
            return true;
        }

        public synchronized void forget(UUID player) {
            last.remove(player);
        }

        public synchronized void clear() {
            last.clear();
        }
    }
}
