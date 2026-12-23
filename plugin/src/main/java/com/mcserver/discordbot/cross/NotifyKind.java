package com.mcserver.discordbot.cross;

import java.util.Locale;

/** What a player can be told about in a private message. */
public enum NotifyKind {
    PAYMENT("money received"),
    AUCTION("auction sales, outbids and waiting items"),
    MAIL("new mail"),
    APPEAL("appeal decisions"),
    EVENT("events you are going to"),
    PUNISHMENT("mutes, warnings, kicks and bans");

    private final String label;

    NotifyKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public String settingKey() {
        return "notifications." + name().toLowerCase(Locale.ROOT);
    }
}
