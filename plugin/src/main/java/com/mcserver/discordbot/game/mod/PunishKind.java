package com.mcserver.discordbot.game.mod;

/** What a stored punishment is. Freeze is not here: it lasts for one session and is never stored. */
public enum PunishKind {
    MUTE("mute"),
    WARN("warning");

    private final String label;

    PunishKind(String label) {
        this.label = label;
    }

    /** The word used in chat ("mute", "warning"). */
    public String label() {
        return label;
    }
}
