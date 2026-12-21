package com.mcserver.discordbot.game.protect;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.TreeSet;

/**
 * The spawn protection settings. {@code radius} is in blocks around the world spawn (0 protects nothing),
 * {@code worlds} are lower-case world names (empty means every world), {@code actions} what is stopped.
 */
public record ProtectSettings(int radius, Set<String> worlds, Set<ProtectAction> actions) {

    public static final int DEFAULT_RADIUS = 16;
    public static final int MAX_RADIUS = 512;
    public static final Set<ProtectAction> DEFAULT_ACTIONS = Collections.unmodifiableSet(EnumSet.of(ProtectAction.BREAK, ProtectAction.PLACE));

    public ProtectSettings {
        if (radius < 0 || radius > MAX_RADIUS) throw new IllegalArgumentException("radius " + radius);
        worlds = Collections.unmodifiableSet(new TreeSet<>(worlds));
        actions = actions.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(EnumSet.copyOf(actions));
    }

    public static ProtectSettings defaults() {
        return new ProtectSettings(DEFAULT_RADIUS, Set.of(), DEFAULT_ACTIONS);
    }

    /** True when the settings protect anything at all. */
    public boolean active() {
        return radius > 0 && !actions.isEmpty();
    }

    /** Whether a world (any case) is covered. */
    public boolean coversWorld(String world) {
        if (world == null) return false;
        return worlds.isEmpty() || worlds.contains(world.toLowerCase(java.util.Locale.ROOT));
    }
}
