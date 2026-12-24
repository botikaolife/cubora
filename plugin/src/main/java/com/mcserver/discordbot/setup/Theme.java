package com.mcserver.discordbot.setup;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A Discord server layout loaded from a JSON file: roles, categories, channels and which Cubora
 * settings each of them should be wired to. Pure data - {@link SetupPlanner} and {@link ServerBuilder}
 * do the work.
 */
public record Theme(String id, String name, String description, List<RoleDef> roles,
                    List<CategoryDef> categories, Map<String, String> bindings) {

    /** Who can see and use a channel. */
    public enum Access {
        /** Everyone can read and write. */
        PUBLIC,
        /** Everyone can read, nobody but staff can write. */
        READ_ONLY,
        /** Only staff roles (and the bot) can see it. */
        STAFF,
        /** Everyone can read, only the owner and admin roles can write. */
        NEWS
    }

    public enum Kind { TEXT, VOICE }

    /** Optional parts of a theme the owner can switch off in the wizard. */
    public static final List<String> FEATURES = List.of("bridge", "voice", "media", "suggestions", "tickets", "events", "market");

    /** The only permissions a theme may give a role. Administrator, Manage Server/Roles/Channels and the like are refused. */
    public static final Set<String> SAFE_PERMISSIONS = Set.of(
            "MESSAGE_MANAGE", "KICK_MEMBERS", "BAN_MEMBERS", "MODERATE_MEMBERS", "VIEW_AUDIT_LOGS",
            "MANAGE_THREADS", "VOICE_MUTE_OTHERS", "VOICE_MOVE_OTHERS", "NICKNAME_MANAGE");

    /** Keys a theme can bind. Value = channel/category/role key defined in the same theme. */
    public static final Set<String> BINDING_KEYS = Set.of(
            "welcome-channel", "goodbye-channel", "bridge-channel", "log-channel", "report-channel",
            "rules-channel", "event-log-channel", "suggestion-channel", "ticket-category", "ticket-staff-role", "member-role", "linked-role", "bot-role");

    /** @param staff true if this role counts as staff (can see STAFF channels and write in READ_ONLY ones) */
    public record RoleDef(String key, String name, int color, boolean hoist, boolean staff, List<String> permissions) { }

    public record CategoryDef(String key, String name, Theme.Access access, String feature, List<ChannelDef> channels) { }

    public record ChannelDef(String key, String name, Kind kind, String topic, Access access, String feature) { }

    /** Discord text channels are lower-case with dashes; voice channel names keep their spacing. Cut at 100 characters. */
    static String channelName(String name, Kind kind) {
        String n = name.trim();
        if (n.length() > 100) n = n.substring(0, 100);
        return kind == Kind.TEXT ? n.toLowerCase(Locale.ROOT).replaceAll("\\s+", "-") : n;
    }
}
