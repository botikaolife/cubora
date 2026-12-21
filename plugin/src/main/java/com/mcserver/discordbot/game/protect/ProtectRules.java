package com.mcserver.discordbot.game.protect;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** The pure rules of spawn protection. No Bukkit types. */
public final class ProtectRules {

    /** A player is told at most this often that an action was refused, so a held key does not flood chat. */
    public static final long NOTICE_GAP_MILLIS = 3_000L;
    public static final int MAX_WORLDS = 50;

    private ProtectRules() {
    }

    /** What was read from the config: the settings and one line per problem. */
    public record Parsed(ProtectSettings settings, List<String> problems) {
    }

    /**
     * Reads the three config values strictly. A missing value (null) is the default and no problem. A bad radius,
     * a value that is not a list, or a non-text list entry is a problem and the default is used for that key; an
     * unknown action word is named and skipped. An empty action list is kept: it protects nothing.
     */
    public static Parsed parse(Object radius, Object worlds, Object actions) {
        List<String> problems = new ArrayList<>();
        int r = ProtectSettings.DEFAULT_RADIUS;
        if (radius != null) {
            if (radius instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue())
                    && n.doubleValue() >= 0 && n.doubleValue() <= ProtectSettings.MAX_RADIUS) {
                r = n.intValue();
            } else {
                problems.add("radius must be a whole number from 0 to " + ProtectSettings.MAX_RADIUS
                        + " (got " + shown(radius) + "), using " + r);
            }
        }
        Set<String> w = new TreeSet<>();
        if (worlds != null) {
            if (worlds instanceof List<?> list) {
                int i = 0;
                for (Object o : list) {
                    i++;
                    if (o instanceof String s && !s.isBlank()) {
                        if (w.size() < MAX_WORLDS) w.add(s.strip().toLowerCase(Locale.ROOT));
                        else problems.add("world #" + i + " ignored: at most " + MAX_WORLDS + " worlds are used");
                    } else {
                        problems.add("world #" + i + " ignored: not a world name (got " + shown(o) + ")");
                    }
                }
            } else {
                problems.add("worlds must be a list of world names (got " + shown(worlds) + "), using every world");
            }
        }
        Set<ProtectAction> a = EnumSet.noneOf(ProtectAction.class);
        if (actions == null) {
            a.addAll(ProtectSettings.DEFAULT_ACTIONS);
        } else if (actions instanceof List<?> list) {
            int i = 0;
            for (Object o : list) {
                i++;
                var found = o instanceof String s ? ProtectAction.byLabel(s) : java.util.Optional.<ProtectAction>empty();
                if (found.isPresent()) a.add(found.get());
                else problems.add("action #" + i + " ignored: unknown action " + shown(o) + " (use break, place or interact)");
            }
        } else {
            problems.add("actions must be a list (got " + shown(actions) + "), using break and place");
            a.addAll(ProtectSettings.DEFAULT_ACTIONS);
        }
        return new Parsed(new ProtectSettings(r, w, a), List.copyOf(problems));
    }

    /**
     * Whether a block position lies inside the protected square around the spawn: every block whose x and z are at
     * most {@code radius} away from the spawn block on both axes, at every height. Radius 0 protects nothing.
     */
    public static boolean inside(int spawnX, int spawnZ, int x, int z, int radius) {
        if (radius <= 0) return false;
        return Math.abs((long) x - spawnX) <= radius && Math.abs((long) z - spawnZ) <= radius;
    }

    /**
     * Whether an action is refused: settings active, the world covered, the action listed, the position inside the
     * zone and the player without the bypass permission.
     */
    public static boolean blocks(ProtectSettings s, ProtectAction action, String world,
                                 int spawnX, int spawnZ, int x, int z, boolean bypass) {
        if (bypass || !s.active() || !s.actions().contains(action) || !s.coversWorld(world)) return false;
        return inside(spawnX, spawnZ, x, z, s.radius());
    }

    /** Whether a refusal notice may be sent now (never sent before, or the gap has passed). */
    public static boolean mayNotify(Long lastMillis, long nowMillis) {
        return lastMillis == null || nowMillis - lastMillis >= NOTICE_GAP_MILLIS;
    }

    private static String shown(Object o) {
        String s = String.valueOf(o);
        return s.length() > 40 ? s.substring(0, 37) + "..." : s;
    }
}
