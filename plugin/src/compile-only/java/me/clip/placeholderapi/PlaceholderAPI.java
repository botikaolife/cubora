package me.clip.placeholderapi;

import org.bukkit.OfflinePlayer;

/**
 * Only the shape of PlaceholderAPI's class, so that Minecord builds without that plugin's own Maven repository. It is
 * left out of the jar; on a server the real class is used.
 */
public final class PlaceholderAPI {

    private PlaceholderAPI() { }

    public static String setPlaceholders(OfflinePlayer player, String text) {
        throw new UnsupportedOperationException("compile-only");
    }
}
