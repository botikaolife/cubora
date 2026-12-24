package com.mcserver.discordbot.linking;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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

    /** The face for a chat message. On a server without Microsoft accounts the UUID is made up, so the name is used there. */
    public static String chatFace(UUID uuid, String name) {
        return uuid.version() == 4 ? avatar(uuid, 128) : BASE + "/avatar/" + URLEncoder.encode(name, StandardCharsets.UTF_8) + "/128";
    }
}
