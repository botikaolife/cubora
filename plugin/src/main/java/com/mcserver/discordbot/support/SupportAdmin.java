package com.mcserver.discordbot.support;

/**
 * The admin side of the four support settings: show them, change one, or put one back to its default.
 * A value out of range is refused with the range, never quietly clamped. No Discord types, so it is unit tested.
 */
public final class SupportAdmin {

    public static final String STATUS = "status";
    public static final String SUGGESTION_CHANNEL = "suggestion-channel";
    public static final String SUGGESTION_COOLDOWN = "suggestion-cooldown";
    public static final String REPORT_COOLDOWN = "report-cooldown";
    public static final String TICKET_LIMIT = "ticket-limit";
    /** The words that put a setting back to its default. */
    public static final String DEFAULT_WORD = "default";

    private final SettingsAccess access;
    private final SupportSettings settings;

    public SupportAdmin(SettingsAccess access, SupportSettings settings) {
        this.access = access;
        this.settings = settings;
    }

    public RulesService.Result apply(String guildId, String action, String channelId, String value) {
        String a = action == null ? STATUS : action.toLowerCase(java.util.Locale.ROOT);
        return switch (a) {
            case STATUS -> new RulesService.Result(status(guildId), true);
            case SUGGESTION_CHANNEL -> channel(guildId, channelId, value);
            case SUGGESTION_COOLDOWN -> number(guildId, SupportSettings.SUGGESTION_COOLDOWN, value, 0, UserCooldown.MAX_SECONDS,
                    "The suggestion cooldown", "seconds", SupportSettings.DEFAULT_SUGGESTION_COOLDOWN);
            case REPORT_COOLDOWN -> number(guildId, SupportSettings.REPORT_COOLDOWN, value, 0, UserCooldown.MAX_SECONDS,
                    "The report cooldown", "seconds", SupportSettings.DEFAULT_REPORT_COOLDOWN);
            case TICKET_LIMIT -> number(guildId, SupportSettings.TICKET_MAX, value, 1, TicketRules.MAX_PER_MEMBER,
                    "The ticket limit", "open tickets per member", TicketRules.DEFAULT_PER_MEMBER);
            default -> new RulesService.Result("Unknown action `" + action + "`. Use status, suggestion-channel, "
                    + "suggestion-cooldown, report-cooldown or ticket-limit.", false);
        };
    }

    public String status(String guildId) {
        String channel = settings.suggestionChannelId(guildId);
        return "**Suggestions:** " + (channel.isEmpty() ? "posted where the command is used" : "posted in <#" + channel + ">")
                + ", cooldown " + describe(settings.suggestionCooldown(guildId))
                + "\n**Reports:** cooldown " + describe(settings.reportCooldown(guildId))
                + "\n**Tickets:** up to " + settings.ticketMaxPerMember(guildId) + " open per member";
    }

    private RulesService.Result channel(String guildId, String channelId, String value) {
        if (value != null && isDefault(value)) {
            access.remove(guildId, SupportSettings.SUGGESTION_CHANNEL);
            return new RulesService.Result("Suggestions are posted where the command is used.", true);
        }
        if (channelId == null || channelId.isBlank()) {
            return new RulesService.Result("Mention the channel: `support suggestion-channel #ideas` (or `default`).", false);
        }
        access.set(guildId, SupportSettings.SUGGESTION_CHANNEL, channelId.trim());
        return new RulesService.Result("Suggestions are posted in <#" + channelId.trim() + ">.", true);
    }

    private RulesService.Result number(String guildId, String key, String value, int min, int max,
                                       String what, String unit, int fallback) {
        if (value == null || value.isBlank()) {
            return new RulesService.Result("Give a number from " + min + " to " + max + " (" + unit + "), or `default`.", false);
        }
        if (isDefault(value)) {
            access.remove(guildId, key);
            return new RulesService.Result(what + " is back to its default: " + fallback + ".", true);
        }
        String t = value.strip();
        if (!t.matches("\\d{1,5}")) {
            return new RulesService.Result("`" + t + "` is not a whole number. Give a number from " + min + " to " + max + ".", false);
        }
        int n = Integer.parseInt(t);
        if (n < min || n > max) {
            return new RulesService.Result(n + " is out of range. " + what + " must be from " + min + " to " + max + " (" + unit + ").", false);
        }
        access.set(guildId, key, String.valueOf(n));
        return new RulesService.Result(what + " is now " + n + ".", true);
    }

    private static boolean isDefault(String value) {
        return DEFAULT_WORD.equalsIgnoreCase(value.strip());
    }

    private static String describe(int seconds) {
        return seconds == 0 ? "off" : seconds + " s";
    }
}
