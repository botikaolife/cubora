package com.mcserver.discordbot.game;

import com.mcserver.discordbot.game.announce.AnnounceRules;
import com.mcserver.discordbot.game.log.LogRules;
import com.mcserver.discordbot.game.mod.ModRules;
import com.mcserver.discordbot.game.mod.PunishRules;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.Plugin;

import java.util.List;

/**
 * Typed access to the {@code gameplay:} section of config.yml. Values are read on every call,
 * so {@code /minecord reload} applies without restarting.
 *
 * <p>The feature switches ({@code homesEnabled()} and friends) come from the shared {@link SettingsService}, which
 * falls back to the old {@code gameplay.<x>.enabled} config.yml paths. A switch changed at runtime therefore
 * takes effect on the next command, without a restart.
 */
public final class GameConfig {

    private final Plugin plugin;
    private final SettingsService settings;

    public GameConfig(Plugin plugin, SettingsService settings) {
        this.plugin = plugin;
        this.settings = settings;
    }

    private FileConfiguration c() {
        return plugin.getConfig();
    }

    private static final String G = "gameplay.";
    public static final long DEFAULT_MUTE_MINUTES = 60;

    public boolean bool(String path, boolean def) { return c().getBoolean(G + path, def); }
    public int integer(String path, int def) { return c().getInt(G + path, def); }
    public double decimal(String path, double def) { return c().getDouble(G + path, def); }
    public String string(String path, String def) { return c().getString(G + path, def); }
    public List<String> strings(String path) { return c().getStringList(G + path); }
    /** The value under {@code gameplay.<path>} as text, or null when config.yml has no such key. For read-only display. */
    public String describe(String path) {
        Object value = c().get(G + path);
        return value == null ? null : String.valueOf(value);
    }

    // --- feature switches
    public boolean homesEnabled() { return settings.isModuleEnabled("homes"); }
    public boolean warpsEnabled() { return settings.isModuleEnabled("warps"); }
    public boolean spawnEnabled() { return settings.isModuleEnabled("spawn"); }
    public boolean tpaEnabled() { return settings.isModuleEnabled("tpa"); }
    public boolean rtpEnabled() { return settings.isModuleEnabled("rtp"); }
    public boolean economyEnabled() { return settings.isModuleEnabled("economy"); }
    public boolean tradeEnabled() { return settings.isModuleEnabled("trade"); }
    public boolean kitsEnabled() { return settings.isModuleEnabled("kits"); }
    public boolean statsEnabled() { return settings.isModuleEnabled("stats"); }
    public boolean moderationEnabled() { return settings.isModuleEnabled("moderation"); }
    public boolean activityEnabled() { return settings.isModuleEnabled("activity"); }
    public boolean announcementsEnabled() { return settings.isModuleEnabled("announcements"); }
    public boolean protectionEnabled() { return settings.isModuleEnabled("protection"); }

    // --- moderation
    /** Length of a {@code /mute} that names none: {@code moderation.default-mute-minutes}, kept inside the allowed range. */
    public long defaultMuteSeconds() {
        return PunishRules.defaultSeconds(c().getLong(G + "moderation.default-mute-minutes", DEFAULT_MUTE_MINUTES));
    }

    /** Commands a muted player may not use; the built-in list when config.yml has no such key (an empty list is kept). */
    public List<String> mutedBlockedCommands() {
        return listOrDefault("moderation.muted-blocked-commands", ModRules.DEFAULT_MUTED_BLOCKED);
    }

    /** Commands a frozen player may still use; the built-in list when config.yml has no such key. */
    public List<String> frozenAllowedCommands() {
        return listOrDefault("moderation.frozen-allowed-commands", ModRules.DEFAULT_FROZEN_ALLOWED);
    }

    private List<String> listOrDefault(String path, List<String> fallback) {
        return c().isList(G + path) ? c().getStringList(G + path) : fallback;
    }

    // --- activity log
    /**
     * The kind words under {@code activity.kinds}, or null when config.yml has no such list so the built-in kinds
     * apply. An empty list is kept and logs nothing.
     */
    public List<String> activityKinds() {
        return c().isList(G + "activity.kinds") ? c().getStringList(G + "activity.kinds") : null;
    }

    /** Commands that keep no arguments in the log; null when config.yml has no such list (the built-in list applies). */
    public List<String> activityPrivateCommands() {
        return c().isList(G + "activity.private-commands") ? c().getStringList(G + "activity.private-commands") : null;
    }

    /** Days a row is kept; {@link LogRules#retentionDays} keeps the number inside its range. */
    public long activityRetentionDays() {
        return c().getLong(G + "activity.retention-days", LogRules.DEFAULT_RETENTION_DAYS);
    }

    // --- announcements
    /**
     * The raw message list under {@code announcements.messages}, or null when the key is missing. Read with
     * {@code getList}: {@code getMapList} would drop the plain-text entries of a list that mixes both forms.
     */
    public List<?> announcementMessages() {
        return c().getList(G + "announcements.messages");
    }

    /** Seconds between two announcements; {@link AnnounceRules#intervalSeconds} keeps the number inside its range. */
    public long announcementIntervalSeconds() {
        return c().getLong(G + "announcements.interval-seconds", AnnounceRules.DEFAULT_INTERVAL_SECONDS);
    }

    /** The order word ({@code order} or {@code random}), or null when config.yml has none. */
    public String announcementMode() {
        return c().getString(G + "announcements.mode");
    }

    // --- spawn protection
    // Raw values (null when the key is missing) go to ProtectRules.parse, which names every bad value. getList and get
    // are used on purpose: getStringList would turn a number into text without a word.
    public Object protectionRadius() { return c().get(G + "protection.radius"); }
    public Object protectionWorlds() { return c().get(G + "protection.worlds"); }
    public Object protectionActions() { return c().get(G + "protection.actions"); }

    // --- teleport behaviour shared by every teleport type
    public int warmupSeconds() { return Math.max(0, integer("teleport.warmup-seconds", 3)); }
    public boolean cancelOnMove() { return bool("teleport.cancel-on-move", true); }
    public boolean cancelOnDamage() { return bool("teleport.cancel-on-damage", true); }
    public boolean safeCheck() { return bool("teleport.safe-check", true); }

    /** Cooldown in seconds for one kind of teleport ("home", "warp", "spawn", "tpa", "rtp", "back"). */
    public int cooldownSeconds(String kind) {
        int def = switch (kind) {
            case "rtp" -> 300;
            case "tpa" -> 10;
            case "back" -> 10;
            case "home", "warp", "spawn" -> 5;
            default -> 0;
        };
        return Math.max(0, integer("teleport.cooldowns." + kind, def));
    }

    /**
     * True when {@code gameplay.worlds.<world>.disabled-modules} lists the module: its commands are refused for
     * players standing in that world. Per-world override only; the module keeps running elsewhere.
     */
    public boolean moduleOffInWorld(String world, String moduleId) {
        for (String id : c().getStringList(G + "worlds." + world + ".disabled-modules")) {
            if (id.equalsIgnoreCase(moduleId)) return true;
        }
        return false;
    }

    // --- money
    public String currencySymbol() { return string("economy.currency-symbol", "$"); }
}
