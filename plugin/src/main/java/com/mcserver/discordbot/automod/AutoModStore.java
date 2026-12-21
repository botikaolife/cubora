package com.mcserver.discordbot.automod;

import com.mcserver.discordbot.util.SettingsStore;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads and saves each server's automod settings in the {@code settings} table. The parsed config is cached,
 * so checking a chat message never touches the disk; every change drops the cached copy.
 */
public class AutoModStore {

    private final SettingsStore settings;
    private final Map<String, AutoModConfig> cache = new ConcurrentHashMap<>();

    public AutoModStore(SettingsStore settings) {
        this.settings = settings;
    }

    public AutoModConfig get(String guildId) {
        AutoModConfig cached = cache.get(guildId);
        if (cached != null) return cached;
        AutoModConfig loaded = AutoModConfig.from(key -> settings.get(guildId, key));
        cache.put(guildId, loaded);
        return loaded;
    }

    public void put(String guildId, String key, String value) {
        settings.set(guildId, key, value);
        cache.remove(guildId);
    }

    public void remove(String guildId, String key) {
        settings.remove(guildId, key);
        cache.remove(guildId);
    }

    public String raw(String guildId, String key) {
        return settings.get(guildId, key);
    }
}
