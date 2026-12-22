package com.mcserver.discordbot.automod;

import java.util.Locale;
import java.util.Optional;

/** The automod rules. Each one can be switched on or off and given its own actions. */
public enum Rule {
    SPAM("spam", "Too many messages in a short time"),
    DUPLICATE("duplicate", "The same message sent again and again"),
    INVITES("invites", "Discord invite links"),
    MENTIONS("mentions", "Too many mentions in one message"),
    CAPS("caps", "Messages that are mostly capital letters"),
    WORDS("words", "Words on the banned list"),
    REPEAT("repeat", "Repeated characters or words (\"aaaaaaaa\", \"buy buy buy buy\")"),
    WAVE("wave", "The same message from several members"),
    LINKS("links", "Any link");

    private final String key;
    private final String description;

    Rule(String key, String description) {
        this.key = key;
        this.description = description;
    }

    public String key() { return key; }

    public String description() { return description; }

    public static Optional<Rule> byKey(String key) {
        if (key == null) return Optional.empty();
        String wanted = key.trim().toLowerCase(Locale.ROOT);
        for (Rule rule : values()) {
            if (rule.key.equals(wanted)) return Optional.of(rule);
        }
        return Optional.empty();
    }
}
