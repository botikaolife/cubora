package com.mcserver.discordbot.linking;

import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Image URLs for a player's skin, served by mc-heads.net; the plugin itself downloads no picture. The skin is named by
 * its own id as soon as the server knows it ({@link SkinWatch} tells it here). By account the service has to ask Mojang
 * first and shows Steve when that fails, and Discord would keep showing the old picture after a change of skin.
 */
public final class SkinRender {

    private static final String BASE = "https://mc-heads.net";
    private static final Pattern TEXTURE = Pattern.compile("[0-9a-f]{20,80}");
    /** Player to the id of the skin they wear. */
    private static final Map<UUID, String> WORN = new ConcurrentHashMap<>();

    /** Player to name, only on servers without Microsoft accounts: the UUID is made up there and nobody else knows it. */
    private static final Map<UUID, String> NAMES = new ConcurrentHashMap<>();

    private SkinRender() { }

    static void called(UUID uuid, String name) {
        if (uuid.version() != 4) NAMES.put(uuid, URLEncoder.encode(name, StandardCharsets.UTF_8));
    }

    /** Remembers what this player wears. @param skin the address at textures.minecraft.net @return false when there is none */
    static boolean remember(UUID uuid, URL skin) {
        String path = skin == null ? "" : skin.getPath();
        String id = path.substring(path.lastIndexOf('/') + 1);
        if (!TEXTURE.matcher(id).matches()) return false;
        WORN.put(uuid, id);
        return true;
    }

    static boolean knows(UUID uuid) {
        return WORN.containsKey(uuid);
    }

    /** Full-body render, turned slightly to the right. */
    public static String body(UUID uuid) {
        return BASE + "/body/" + who(uuid) + "/right";
    }

    /** Flat face icon. {@code size} is clamped to 16-128 pixels. */
    public static String avatar(UUID uuid, int size) {
        return BASE + "/avatar/" + who(uuid) + "/" + Math.max(16, Math.min(128, size));
    }

    /** The face for a chat message. On a server without Microsoft accounts the UUID is made up, so the name is used there. */
    public static String chatFace(UUID uuid, String name) {
        return uuid.version() == 4 || knows(uuid) ? avatar(uuid, 128) : BASE + "/avatar/" + URLEncoder.encode(name, StandardCharsets.UTF_8) + "/128";
    }

    private static String who(UUID uuid) {
        return WORN.getOrDefault(uuid, NAMES.getOrDefault(uuid, uuid.toString()));
    }
}
