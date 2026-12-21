package com.mcserver.discordbot.game.protect;

import java.util.Locale;
import java.util.Optional;

/** What a player may be stopped from doing inside the protected area around a world's spawn. */
public enum ProtectAction {
    /** Breaking a block. */
    BREAK("break"),
    /** Placing a block (buckets and similar included). */
    PLACE("place"),
    /** Using a block: doors, chests, buttons, levers. */
    INTERACT("interact");

    private final String label;

    ProtectAction(String label) {
        this.label = label;
    }

    /** The word used in the config. */
    public String label() {
        return label;
    }

    /** The action for a config word, ignoring case and spaces; empty when the word is not an action. */
    public static Optional<ProtectAction> byLabel(String word) {
        if (word == null) return Optional.empty();
        String w = word.strip().toLowerCase(Locale.ROOT);
        for (ProtectAction a : values()) {
            if (a.label.equals(w)) return Optional.of(a);
        }
        return Optional.empty();
    }
}
