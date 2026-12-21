package com.mcserver.discordbot.admin;

/** Permission tiers for Discord-side server administration. Higher tiers include everything below them. */
public enum Tier {
    NONE("nobody"),
    /** Read-only and low-risk: status, players, whitelist list, say. */
    HELPER("helper"),
    /** Changes the server: whitelist edits, save, stop/restart, broadcast. Discord Administrators land here. */
    ADMIN("admin"),
    /** Dangerous stuff (console, op). Only users listed in {@code server-admin.owner-user-ids}. */
    OWNER("owner");

    private final String label;

    Tier(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean atLeast(Tier minimum) {
        return ordinal() >= minimum.ordinal();
    }
}
