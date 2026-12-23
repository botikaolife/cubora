package com.mcserver.discordbot.guild;

import com.mcserver.discordbot.support.SettingsAccess;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Typed per-server settings for the Discord modules, over the settings table. Every value is keyed by server, so
 * one bot can serve several servers with different channels, roles and limits.
 */
public final class GuildConfig {

    private static final Pattern SNOWFLAKE = Pattern.compile("\\d{15,20}");

    private final SettingsAccess store;
    private final java.util.Map<String, java.util.function.Supplier<String>> fallbacks = new java.util.concurrent.ConcurrentHashMap<>();

    public GuildConfig(SettingsAccess store) {
        this.store = store;
    }

    /** A config.yml value used when a server has stored nothing for {@code key} (older settings that lived there). */
    public GuildConfig fallback(String key, java.util.function.Supplier<String> value) {
        fallbacks.put(key, value);
        return this;
    }

    private String raw(String guildId, String key) {
        String value = store.get(guildId, key);
        if (value == null || value.isBlank()) {
            java.util.function.Supplier<String> f = fallbacks.get(key);
            if (f != null) return f.get();
        }
        return value;
    }

    public SettingsAccess store() {
        return store;
    }

    public String text(String guildId, String key, String fallback) {
        String value = raw(guildId, key);
        return value == null || value.isBlank() ? fallback : value;
    }

    /** A channel or role id, or "" when none is set or the stored value is not an id. */
    public String id(String guildId, String key) {
        String value = raw(guildId, key);
        return value != null && SNOWFLAKE.matcher(value).matches() ? value : "";
    }

    /** The text channel stored under {@code key}, or null when none is set or it is gone. JDA refuses an empty id. */
    public TextChannel channel(Guild guild, String key) {
        String id = id(guild.getId(), key);
        return id.isEmpty() ? null : guild.getTextChannelById(id);
    }

    /** The role stored under {@code key}, or null when none is set or it is gone. */
    public Role role(Guild guild, String key) {
        String id = id(guild.getId(), key);
        return id.isEmpty() ? null : guild.getRoleById(id);
    }

    /** The category stored under {@code key}, or null when none is set or it is gone. */
    public Category category(Guild guild, String key) {
        String id = id(guild.getId(), key);
        return id.isEmpty() ? null : guild.getCategoryById(id);
    }

    public long number(String guildId, String key, long fallback, long min, long max) {
        String value = raw(guildId, key);
        if (value == null) return fallback;
        try {
            long parsed = Long.parseLong(value.trim());
            return Math.max(min, Math.min(max, parsed));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public boolean flag(String guildId, String key, boolean fallback) {
        String value = raw(guildId, key);
        if (value == null) return fallback;
        return value.equalsIgnoreCase("true") || value.equalsIgnoreCase("on") || value.equals("1");
    }

    /** A comma-separated list of ids, without blanks, duplicates or values that are not ids. */
    public List<String> ids(String guildId, String key) {
        String value = raw(guildId, key);
        List<String> out = new ArrayList<>();
        if (value == null) return out;
        for (String part : value.split(",")) {
            String id = part.trim();
            if (SNOWFLAKE.matcher(id).matches() && !out.contains(id)) out.add(id);
        }
        return out;
    }

    /** A list kept with {@code |} between items (form questions, labels). */
    public List<String> list(String guildId, String key) {
        String value = raw(guildId, key);
        if (value == null || value.isBlank()) return new ArrayList<>();
        return new ArrayList<>(Arrays.stream(value.split("\\|")).map(String::trim).filter(s -> !s.isEmpty()).toList());
    }

    public void set(String guildId, String key, String value) {
        if (value == null || value.isBlank()) store.remove(guildId, key);
        else store.set(guildId, key, value);
    }

    public void setFlag(String guildId, String key, boolean value) {
        store.set(guildId, key, value ? "true" : "false");
    }

    public void setIds(String guildId, String key, List<String> ids) {
        set(guildId, key, String.join(",", ids));
    }

    public void setList(String guildId, String key, List<String> items) {
        set(guildId, key, String.join(" | ", items));
    }

    public static boolean isId(String value) {
        return value != null && SNOWFLAKE.matcher(value).matches();
    }
}
