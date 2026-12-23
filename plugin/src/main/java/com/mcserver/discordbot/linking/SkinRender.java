package com.mcserver.discordbot.linking;

import java.util.UUID;

/**
 * Image URLs for a player's skin, keyed by UUID so they follow skin changes and name changes.
 * Served by mc-heads.net; nothing is downloaded or stored by the plugin.
 */
public final class SkinRender {

    private static final String BASE = "https://mc-heads.net";

    private SkinRender() { }

    /** Full-body render, turned slightly to the right. */
    public static String body(UUID uuid) {
        return BASE + "/body/" + uuid + "/right";
    }

    /** Flat face icon. {@code size} is clamped to 16-128 pixels. */
    public static String avatar(UUID uuid, int size) {
        return BASE + "/avatar/" + uuid + "/" + Math.max(16, Math.min(128, size));
    }
}
