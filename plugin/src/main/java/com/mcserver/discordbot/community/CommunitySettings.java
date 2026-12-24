package com.mcserver.discordbot.community;

import com.mcserver.discordbot.util.SettingsStore;

import java.util.Set;

/**
 * Per-server welcome, goodbye and autorole settings, stored in the {@code settings} table.
 * Everything is off until an admin turns it on with {@code /welcome}, {@code /goodbye}, {@code /autorole}
 * or the setup wizard, so installing the plugin never starts posting by itself.
 */
public class CommunitySettings {

    public static final String WELCOME = "welcome";
    public static final String GOODBYE = "goodbye";

    public static final String DEFAULT_WELCOME = "Welcome to **{server}**, {mention}! You are member #{count}.";
    public static final String DEFAULT_GOODBYE = "**{name}** left the server. We are now {count} members.";
    public static final int MAX_TEMPLATE_LENGTH = 1500;

    public static final String AUTOROLE_ENABLED = "autorole.enabled";
    public static final String AUTOROLE_MEMBER_ROLE = "autorole.member-role-id";
    public static final String AUTOROLE_BOT_ROLE = "autorole.bot-role-id";
    public static final String AUTOROLE_EXCLUDED = "autorole.exclude-ids";

    /** Welcome or goodbye settings of one server. */
    public record Message(boolean enabled, String channelId, String template, boolean embed, boolean linkHint) {
        public boolean usable() {
            return enabled && channelId != null && !channelId.isBlank();
        }
    }

    public record AutoRole(boolean enabled, String memberRoleId, String botRoleId, Set<String> excludedUserIds) { }

    private final SettingsStore settings;

    public CommunitySettings(SettingsStore settings) {
        this.settings = settings;
    }

    /** @param kind {@link #WELCOME} or {@link #GOODBYE} */
    public Message message(String guildId, String kind) {
        String fallback = kind.equals(GOODBYE) ? DEFAULT_GOODBYE : DEFAULT_WELCOME;
        String template = settings.get(guildId, kind + ".message");
        return new Message(
                flag(guildId, kind + ".enabled", false),
                settings.get(guildId, kind + ".channel-id", ""),
                template == null || template.isBlank() ? fallback : template,
                flag(guildId, kind + ".embed", false),
                flag(guildId, kind + ".link-hint", kind.equals(WELCOME)));
    }

    public void setEnabled(String guildId, String kind, boolean enabled) {
        settings.set(guildId, kind + ".enabled", String.valueOf(enabled));
    }

    public void setChannel(String guildId, String kind, String channelId) {
        settings.set(guildId, kind + ".channel-id", channelId);
    }

    public void setTemplate(String guildId, String kind, String template) {
        settings.set(guildId, kind + ".message", template);
    }

    public void resetTemplate(String guildId, String kind) {
        settings.remove(guildId, kind + ".message");
    }

    public void setEmbed(String guildId, String kind, boolean embed) {
        settings.set(guildId, kind + ".embed", String.valueOf(embed));
    }

    public void setLinkHint(String guildId, String kind, boolean on) {
        settings.set(guildId, kind + ".link-hint", String.valueOf(on));
    }

    public AutoRole autoRole(String guildId) {
        return new AutoRole(
                flag(guildId, AUTOROLE_ENABLED, false),
                settings.get(guildId, AUTOROLE_MEMBER_ROLE, ""),
                settings.get(guildId, AUTOROLE_BOT_ROLE, ""),
                AutoRoleRules.parseIds(settings.get(guildId, AUTOROLE_EXCLUDED, "")));
    }

    public void setAutoRoleEnabled(String guildId, boolean enabled) {
        settings.set(guildId, AUTOROLE_ENABLED, String.valueOf(enabled));
    }

    public void setMemberRole(String guildId, String roleId) {
        settings.set(guildId, AUTOROLE_MEMBER_ROLE, roleId);
    }

    public void setBotRole(String guildId, String roleId) {
        if (roleId == null || roleId.isBlank()) settings.remove(guildId, AUTOROLE_BOT_ROLE);
        else settings.set(guildId, AUTOROLE_BOT_ROLE, roleId);
    }

    public void setExcluded(String guildId, Set<String> userIds) {
        settings.set(guildId, AUTOROLE_EXCLUDED, AutoRoleRules.joinIds(userIds));
    }

    /** The drawn welcome picture of one server. On until an admin switches it off. */
    public record Picture(boolean enabled, String style, String title) { }

    public static final String DEFAULT_TITLE = "Welcome!";

    public Picture picture(String guildId) {
        return new Picture(flag(guildId, "welcome.picture", true), settings.get(guildId, "welcome.picture-style", "grass"),
                settings.get(guildId, "welcome.picture-title", DEFAULT_TITLE));
    }

    public void setPicture(String guildId, boolean on) {
        settings.set(guildId, "welcome.picture", String.valueOf(on));
    }

    public void setPictureStyle(String guildId, String style) {
        settings.set(guildId, "welcome.picture-style", style);
    }

    public void setPictureTitle(String guildId, String title) {
        settings.set(guildId, "welcome.picture-title", title);
    }

    private boolean flag(String guildId, String key, boolean fallback) {
        String value = settings.get(guildId, key);
        return value == null ? fallback : value.equalsIgnoreCase("true");
    }
}
