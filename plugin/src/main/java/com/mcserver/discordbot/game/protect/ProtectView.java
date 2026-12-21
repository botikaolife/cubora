package com.mcserver.discordbot.game.protect;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Texts of spawn protection. No Bukkit types, no colour codes. */
public final class ProtectView {

    private ProtectView() {
    }

    /** What the player sees when an action is refused. */
    public static String refusal(ProtectAction action) {
        return switch (action) {
            case BREAK -> "You cannot break blocks this close to spawn.";
            case PLACE -> "You cannot place blocks this close to spawn.";
            case INTERACT -> "You cannot use blocks this close to spawn.";
        };
    }

    /** One line saying what is protected. */
    public static String status(ProtectSettings s) {
        if (s.radius() == 0) return "Spawn protection is off: the radius is 0.";
        if (s.actions().isEmpty()) return "Spawn protection is off: no action is listed.";
        String actions = s.actions().stream().map(ProtectAction::label).collect(Collectors.joining(", "));
        String worlds = s.worlds().isEmpty() ? "every world" : s.worlds().size() == 1
                ? "world " + s.worlds().iterator().next()
                : "worlds " + String.join(", ", s.worlds());
        return "Spawn protection: " + s.radius() + " blocks around the spawn of " + worlds + " (stopped: " + actions + ").";
    }

    /** Console lines for config problems, at most {@code max} then a count of the rest. */
    public static List<String> problemLines(List<String> problems, int max) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < problems.size() && i < max; i++) out.add("gameplay.protection: " + problems.get(i));
        if (problems.size() > max) out.add("gameplay.protection: ... and " + (problems.size() - max) + " more problems");
        return out;
    }
}
