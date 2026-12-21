package com.mcserver.discordbot.game.log;

import java.util.Locale;
import java.util.Optional;

/** What an activity log row records. Names are what an admin writes in {@code config.yml}. */
public enum LogKind {
    JOIN("join", true),
    QUIT("quit", true),
    DEATH("death", true),
    /** Typed commands. Off by default: a command line can hold private text, so an admin must choose it. */
    COMMAND("command", false);

    private final String label;
    private final boolean defaultOn;

    LogKind(String label, boolean defaultOn) {
        this.label = label;
        this.defaultOn = defaultOn;
    }

    /** The lower case word used in config and chat. */
    public String label() {
        return label;
    }

    public boolean defaultOn() {
        return defaultOn;
    }

    /** The kind named by a config word (case and spaces ignored), empty when no kind has that name. */
    public static Optional<LogKind> byLabel(String raw) {
        if (raw == null) return Optional.empty();
        String text = raw.trim().toLowerCase(Locale.ROOT);
        for (LogKind kind : values()) {
            if (kind.label.equals(text)) return Optional.of(kind);
        }
        return Optional.empty();
    }
}
