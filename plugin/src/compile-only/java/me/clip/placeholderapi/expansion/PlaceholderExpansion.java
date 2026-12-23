package me.clip.placeholderapi.expansion;

import org.bukkit.OfflinePlayer;

/** Only the shape of PlaceholderAPI's class; see {@link me.clip.placeholderapi.PlaceholderAPI}. */
public abstract class PlaceholderExpansion {

    public abstract String getIdentifier();

    public abstract String getAuthor();

    public abstract String getVersion();

    public boolean persist() {
        return false;
    }

    public String onRequest(OfflinePlayer player, String params) {
        return null;
    }

    public boolean register() {
        throw new UnsupportedOperationException("compile-only");
    }

    public final boolean unregister() {
        throw new UnsupportedOperationException("compile-only");
    }
}
