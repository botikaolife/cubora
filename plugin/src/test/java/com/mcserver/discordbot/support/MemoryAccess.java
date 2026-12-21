package com.mcserver.discordbot.support;

import java.util.HashMap;
import java.util.Map;

/** An in-memory stand-in for the per-server settings table, for the support tests. */
final class MemoryAccess implements SettingsAccess {
    final Map<String, String> values = new HashMap<>();

    @Override public String get(String guildId, String key) { return values.get(guildId + "|" + key); }
    @Override public void set(String guildId, String key, String value) { values.put(guildId + "|" + key, value); }
    @Override public void remove(String guildId, String key) { values.remove(guildId + "|" + key); }
}
