package com.mcserver.discordbot.settings;

import com.mcserver.discordbot.bridge.BridgeEvent;

/**
 * The modules this build knows about. The gameplay switches keep reading the old {@code gameplay.<x>.enabled}
 * config.yml paths as a fallback, so servers that already turned something off stay off after upgrading.
 */
public final class ModuleCatalog {

    private ModuleCatalog() { }

    public static ModuleRegistry defaults() {
        ModuleRegistry r = new ModuleRegistry();
        gameplay(r, "homes", "Homes", "Set and teleport to personal homes.");
        gameplay(r, "warps", "Warps", "Server warps players can teleport to.");
        gameplay(r, "spawn", "Spawn", "The /spawn point.");
        gameplay(r, "tpa", "Teleport requests", "Ask another player to teleport to you or you to them.");
        gameplay(r, "rtp", "Random teleport", "Teleport to a random safe place.");
        gameplay(r, "economy", "Economy", "Balances, paying players and the money ledger.");
        gameplay(r, "trade", "Trading", "Safe player-to-player item and money trades.");
        gameplay(r, "kits", "Kits", "Claimable item kits with cooldowns.");
        gameplay(r, "stats", "Statistics", "Player profiles, playtime and counters.");
        gameplay(r, "moderation", "Moderation", "Staff mutes, warnings and freezes for Minecraft players.");
        gameplay(r, "activity", "Activity log", "Staff log of joins, quits, deaths and optionally commands, read with /activity.");
        gameplay(r, "announcements", "Announcements", "Rotating chat messages on a timer, set in config.yml and managed with /announcements.");
        gameplay(r, "protection", "Spawn protection", "Stops players without the bypass permission from building near a world spawn.");
        r.register(new ModuleDefinition("leveling", "Leveling", "Chat XP, levels, /rank and /leaderboard on Discord.",
                ModuleSide.DISCORD, true, "features.leveling"));
        r.define(SettingDefinition.integer("leveling.xp-per-message", "leveling", 15, 1, 1000, "leveling.xp-per-message",
                "XP given for a chat message."));
        r.define(SettingDefinition.integer("leveling.cooldown-seconds", "leveling", 60, 0, 86400, "leveling.cooldown-seconds",
                "Seconds a member must wait between messages that give XP."));
        r.register(new ModuleDefinition("automod", "AutoMod", "Discord chat rules: spam, invites, caps, banned words and /automod.",
                ModuleSide.DISCORD, true, null));
        r.register(new ModuleDefinition(BridgeEvent.MODULE, "Chat bridge",
                "Minecraft chat and events in a Discord channel, and Discord messages in game. See /bridge.",
                ModuleSide.DISCORD, true, null));
        for (BridgeEvent e : BridgeEvent.values()) {
            r.define(SettingDefinition.bool(e.key(), BridgeEvent.MODULE, true, e.legacyPath(), e.description()));
        }
        return r;
    }

    private static void gameplay(ModuleRegistry r, String id, String name, String description) {
        r.register(new ModuleDefinition(id, name, description, ModuleSide.MINECRAFT, true, "gameplay." + id + ".enabled"));
    }
}
