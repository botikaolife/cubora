package com.mcserver.discordbot.game.announce;

import java.util.Locale;
import java.util.Optional;

/** The order in which the announcements are sent. */
public enum AnnounceMode {
    /** One after the other, in the order of the list, then from the start again. */
    ORDER("order"),
    /** A random message each time, never the same one twice in a row (when there are two or more). */
    RANDOM("random");

    private final String label;

    AnnounceMode(String label) {
        this.label = label;
    }

    /** The word used in the config. */
    public String label() {
        return label;
    }

    /** The mode for a config word, ignoring case and spaces; empty when the word is not a mode. */
    public static Optional<AnnounceMode> byLabel(String word) {
        if (word == null) return Optional.empty();
        String w = word.strip().toLowerCase(Locale.ROOT);
        for (AnnounceMode m : values()) {
            if (m.label.equals(w)) return Optional.of(m);
        }
        return Optional.empty();
    }
}
