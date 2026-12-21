package com.mcserver.discordbot.support;

import com.mcserver.discordbot.util.ConfigValidator;

import java.util.function.BiFunction;

/**
 * Reads the support settings (suggestions, reports, tickets) through a lookup of (guild id, key), which in
 * the plugin is the per-guild settings table. A missing, blank, unparsable or out-of-range value gives the
 * documented default, never an exception, so a typo in a setting cannot break a command.
 * No Discord types, so it is unit tested.
 */
public final class SupportSettings {

    public static final String SUGGESTION_CHANNEL = "suggestion-channel-id";
    public static final String SUGGESTION_COOLDOWN = "suggestion-cooldown-seconds";
    public static final String REPORT_COOLDOWN = "report-cooldown-seconds";
    public static final String TICKET_MAX = "ticket-max-per-member";

    public static final int DEFAULT_SUGGESTION_COOLDOWN = 60;
    public static final int DEFAULT_REPORT_COOLDOWN = 30;

    private final BiFunction<String, String, String> lookup;

    public SupportSettings(BiFunction<String, String, String> lookup) {
        this.lookup = lookup;
    }

    /** The suggestion channel id, or "" (post where the command was used). An invalid id counts as unset. */
    public String suggestionChannelId(String guildId) {
        String raw = lookup.apply(guildId, SUGGESTION_CHANNEL);
        if (raw == null || raw.isBlank()) return "";
        String id = raw.trim();
        return ConfigValidator.isValidOptionalId(id) ? id : "";
    }

    /** Seconds between two suggestions by one member, 0..3600, default 60 (0 switches the cooldown off). */
    public int suggestionCooldown(String guildId) {
        return UserCooldown.seconds(integer(guildId, SUGGESTION_COOLDOWN), DEFAULT_SUGGESTION_COOLDOWN);
    }

    /** Seconds between two reports by one member, 0..3600, default 30. */
    public int reportCooldown(String guildId) {
        return UserCooldown.seconds(integer(guildId, REPORT_COOLDOWN), DEFAULT_REPORT_COOLDOWN);
    }

    /** Open tickets one member may hold, 1..5, default 1. */
    public int ticketMaxPerMember(String guildId) {
        return TicketRules.perMember(integer(guildId, TICKET_MAX));
    }

    private Integer integer(String guildId, String key) {
        String raw = lookup.apply(guildId, key);
        if (raw == null || raw.isBlank()) return null;
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
