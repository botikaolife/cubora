package com.mcserver.discordbot.modcmd;

import com.mcserver.discordbot.support.SettingsAccess;

import java.util.Collection;
import java.util.List;

/** The per-server list of channels this bot locked, kept in the settings table. All methods are synchronized
 *  because the Discord callbacks of one lockdown finish on several threads. */
public final class LockRegistry {
    private final SettingsAccess settings;

    public LockRegistry(SettingsAccess settings) { this.settings = settings; }

    public synchronized List<String> mine(String guildId) {
        return LockState.decode(settings.get(guildId, LockState.KEY));
    }

    public synchronized boolean isMine(String guildId, String channelId) {
        return mine(guildId).contains(channelId);
    }

    public synchronized void track(String guildId, Collection<String> ids) {
        if (ids.isEmpty()) return;
        settings.set(guildId, LockState.KEY, LockState.add(settings.get(guildId, LockState.KEY), ids));
    }

    public synchronized void untrack(String guildId, Collection<String> ids) {
        if (ids.isEmpty()) return;
        String next = LockState.remove(settings.get(guildId, LockState.KEY), ids);
        if (next.isEmpty()) settings.remove(guildId, LockState.KEY); else settings.set(guildId, LockState.KEY, next);
    }
}
