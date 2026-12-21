package com.mcserver.discordbot.automod;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** What automod does when a rule is broken. Any combination can be used per rule. */
public enum Action {
    DELETE, WARN, TIMEOUT, LOG;

    public static Optional<Action> byKey(String key) {
        if (key == null) return Optional.empty();
        try {
            return Optional.of(valueOf(key.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * Parses "delete,warn" (commas or spaces). Returns null if any word is not an action, so a typo is
     * reported instead of silently dropping part of what the admin asked for.
     */
    public static Set<Action> parseList(String text) {
        Set<Action> actions = EnumSet.noneOf(Action.class);
        if (text == null) return null;
        for (String part : text.split("[,\\s]+")) {
            if (part.isBlank()) continue;
            Optional<Action> action = byKey(part);
            if (action.isEmpty()) return null;
            actions.add(action.get());
        }
        return actions;
    }

    public static String format(Set<Action> actions) {
        if (actions.isEmpty()) return "none";
        StringBuilder out = new StringBuilder();
        for (Action action : values()) {
            if (!actions.contains(action)) continue;
            if (out.length() > 0) out.append(',');
            out.append(action.name().toLowerCase(Locale.ROOT));
        }
        return out.toString();
    }
}
