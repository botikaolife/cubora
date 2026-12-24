package com.mcserver.discordbot.config;

import com.mcserver.discordbot.OldName;
import com.mcserver.discordbot.util.ConfigValidator;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Validated, immutable snapshot of {@code config.yml}. Bad values never stop the
 * plugin: each one is replaced by its default and reported through the warning
 * callback.
 */
public record PluginConfig(
        String token,
        String prefix,
        boolean prefixCommands,
        boolean leveling,
        Set<String> disabledCommands,
        String bridgeChannelId,
        long xpPerMessage,
        long xpCooldownSeconds,
        String reportChannelId,
        String ticketCategoryId,
        String ticketStaffRoleId,
        boolean promptOnJoin,
        Set<String> helperRoleIds,
        Set<String> adminRoleIds,
        Set<String> ownerUserIds,
        boolean allowConsole,
        String logChannelId,
        String linkedRoleId,
        boolean linkedSkinRender,
        boolean pvpDefaultEnabled,
        long pvpToggleCooldownSeconds,
        boolean pvpActionBar,
        boolean firstRunDm,
        boolean autoBuild,
        boolean playerHeads) {

    public static final String TOKEN_PLACEHOLDER = "YOUR_BOT_TOKEN_HERE";
    /** An environment variable for the token, so it need not be in a file. It wins over config.yml. */
    public static final String TOKEN_VARIABLE = "CUBORA_TOKEN";
    public static final long DEFAULT_XP_PER_MESSAGE = 15;
    public static final long DEFAULT_XP_COOLDOWN_SECONDS = 60;
    public static final long DEFAULT_PVP_COOLDOWN_SECONDS = 30;
    public static final long MAX_PVP_COOLDOWN_SECONDS = 3600;

    public boolean hasToken() {
        return token != null && !token.isBlank() && !token.equals(TOKEN_PLACEHOLDER);
    }

    public boolean isDisabled(String commandName) {
        return disabledCommands.contains(commandName.toLowerCase(Locale.ROOT));
    }

    /** The token from the environment, or null. */
    public static String systemToken() {
        String token = System.getenv(TOKEN_VARIABLE);
        return token != null ? token : System.getenv(OldName.TOKEN_VARIABLE);
    }

    public static PluginConfig from(ConfigSource src, Consumer<String> warn) {
        return from(src, systemToken(), warn);
    }

    static PluginConfig from(ConfigSource src, String environmentToken, Consumer<String> warn) {
        String token = environmentToken != null && !environmentToken.isBlank() ? environmentToken.trim() : src.getString("token", "").trim();

        String prefix = src.getString("prefix", "!");
        if (!ConfigValidator.isValidPrefix(prefix)) {
            warn.accept("prefix in config.yml must be 1-5 characters with no spaces - using \"!\" instead.");
            prefix = "!";
        }

        long xp = src.getLong("leveling.xp-per-message", DEFAULT_XP_PER_MESSAGE);
        long cooldown = src.getLong("leveling.cooldown-seconds", DEFAULT_XP_COOLDOWN_SECONDS);
        if (xp <= 0 || cooldown < 0) {
            warn.accept("leveling.xp-per-message must be > 0 and leveling.cooldown-seconds >= 0 - using defaults ("
                    + DEFAULT_XP_PER_MESSAGE + " / " + DEFAULT_XP_COOLDOWN_SECONDS + ").");
            xp = DEFAULT_XP_PER_MESSAGE;
            cooldown = DEFAULT_XP_COOLDOWN_SECONDS;
        }

        long pvpCooldown = src.getLong("pvp.toggle-cooldown-seconds", DEFAULT_PVP_COOLDOWN_SECONDS);
        if (pvpCooldown < 0 || pvpCooldown > MAX_PVP_COOLDOWN_SECONDS) {
            warn.accept("pvp.toggle-cooldown-seconds must be between 0 and " + MAX_PVP_COOLDOWN_SECONDS
                    + " - using " + DEFAULT_PVP_COOLDOWN_SECONDS + ".");
            pvpCooldown = DEFAULT_PVP_COOLDOWN_SECONDS;
        }

        Set<String> disabled = new HashSet<>();
        for (String name : src.getStringList("disabled-commands")) {
            if (name != null && !name.isBlank()) disabled.add(name.trim().toLowerCase(Locale.ROOT));
        }

        return new PluginConfig(
                token,
                prefix.trim(),
                src.getBoolean("features.prefix-commands", true),
                src.getBoolean("features.leveling", true),
                Set.copyOf(disabled),
                id(src, "bridge.channel-id", warn),
                xp,
                cooldown,
                id(src, "report-channel-id", warn),
                id(src, "ticket-category-id", warn),
                id(src, "ticket-staff-role-id", warn),
                src.getBoolean("linking.prompt-on-join", true),
                idSet(src, "server-admin.helper-role-ids", warn),
                idSet(src, "server-admin.admin-role-ids", warn),
                idSet(src, "server-admin.owner-user-ids", warn),
                src.getBoolean("server-admin.allow-console", false),
                id(src, "server-admin.log-channel-id", warn),
                id(src, "linked.role-id", warn),
                src.getBoolean("linked.skin-render", true),
                src.getBoolean("pvp.default-enabled", true),
                pvpCooldown,
                src.getBoolean("pvp.action-bar", true),
                src.getBoolean("setup.first-run-dm", true),
                src.getBoolean("setup.auto-build", true),
                src.getBoolean("bridge.player-heads", true));
    }

    /** A list of Discord IDs; entries that are not valid IDs are skipped with a warning. */
    private static Set<String> idSet(ConfigSource src, String key, Consumer<String> warn) {
        Set<String> ids = new HashSet<>();
        for (String raw : src.getStringList(key)) {
            if (raw == null || raw.isBlank()) continue;
            String trimmed = raw.trim();
            if (ConfigValidator.isValidOptionalId(trimmed)) {
                ids.add(trimmed);
            } else {
                warn.accept(key + " in config.yml has an entry that isn't a valid Discord ID (expected 15-20 digits) - skipping it.");
            }
        }
        return Set.copyOf(ids);
    }

    private static String id(ConfigSource src, String key, Consumer<String> warn) {
        String value = src.getString(key, "");
        if (!ConfigValidator.isValidOptionalId(value)) {
            warn.accept(key + " in config.yml isn't a valid Discord ID (expected 15-20 digits) - ignoring it.");
            return "";
        }
        return ConfigValidator.cleanId(value);
    }
}
