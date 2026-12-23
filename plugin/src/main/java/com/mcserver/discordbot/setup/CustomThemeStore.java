package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.util.SettingsStore;

/** One saved {@link CustomTheme} per Discord server, kept as text in the per-guild settings table. */
public class CustomThemeStore {

    public static final String KEY = "setup.custom-theme";

    private final SettingsStore settings;

    public CustomThemeStore(SettingsStore settings) {
        this.settings = settings;
    }

    /** Replaces the server's saved layout. */
    public void save(String guildId, CustomTheme theme) {
        settings.set(guildId, KEY, theme.encode());
    }

    /** The saved text as stored, or null when the server has none (a blank value counts as none). */
    public String raw(String guildId) {
        String value = settings.get(guildId, KEY);
        return value == null || value.isBlank() ? null : value;
    }

    /** The saved layout, or null when none is saved or the stored text is damaged (see {@link ThemeResolver}). */
    public CustomTheme load(String guildId) {
        String raw = raw(guildId);
        if (raw == null) return null;
        try {
            return CustomTheme.decode(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public boolean has(String guildId) {
        return raw(guildId) != null;
    }

    /** Forgets the saved layout. Servers already built from it are not touched. */
    public void clear(String guildId) {
        settings.remove(guildId, KEY);
    }
}
