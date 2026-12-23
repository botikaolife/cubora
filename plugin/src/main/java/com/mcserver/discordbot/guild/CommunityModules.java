package com.mcserver.discordbot.guild;

import net.dv8tion.jda.api.Permission;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The MAJOR-II Discord community modules: id, name, description, the slash commands each one owns and the least
 * permissions the bot needs for it. Used by the module catalog, the per-server switches and {@code /modules
 * permissions}. Pure data, so it is unit tested.
 */
public final class CommunityModules {

    public record Def(String id, String name, String description, List<String> commands, Set<Permission> botPermissions) { }

    private static final Set<Permission> POST = EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_EMBED_LINKS);

    public static final List<Def> ALL = List.of(
            def("verify", "Verification", "A verify button that gives a role, with account-age, linked-account and question checks.",
                    List.of("verify"), Permission.MANAGE_ROLES),
            def("rolemenus", "Role menus", "Button and select-menu self roles, with single-choice menus.",
                    List.of("rolemenu"), Permission.MANAGE_ROLES),
            def("profiles", "Profiles", "Community profiles with level, bio, join date and opt-in Minecraft name.",
                    List.of("profile")),
            def("cases", "Cases", "Moderation cases: look up, edit reasons and add staff notes, with a mod-log feed.",
                    List.of("case")),
            def("antiraid", "Anti-raid", "Spots join floods and young accounts; alerts staff or removes raiders.",
                    List.of("antiraid"), Permission.KICK_MEMBERS),
            def("logs", "Server logs", "Message, member, role, channel, voice and bot-action logs in a log channel.",
                    List.of("logs")),
            def("tickets", "Ticket desk", "Ticket panels with forms, claims, assignment, transcripts, ratings and retention.",
                    List.of("tickets"), Permission.MANAGE_CHANNEL, Permission.MANAGE_PERMISSIONS, Permission.MESSAGE_HISTORY,
                    Permission.MESSAGE_ATTACH_FILES),
            def("giveaways", "Giveaways", "Button giveaways with role or linked-account rules, rerolls and audit.",
                    List.of("giveaway")),
            def("suggestions", "Suggestion decisions", "Numbered suggestions that staff approve, deny or mark as done.",
                    List.of("suggestion"), Permission.MESSAGE_ADD_REACTION),
            def("starboard", "Starboard", "Messages with enough stars are copied to a starboard channel.",
                    List.of("starboard"), Permission.MESSAGE_HISTORY),
            def("events", "Events", "Scheduled events with RSVP buttons and reminders, in the server's time zone.",
                    List.of("event")),
            def("applications", "Applications", "Application forms, a review queue, interviews and decisions.",
                    List.of("application"), Permission.MANAGE_ROLES, Permission.MANAGE_CHANNEL),
            def("voice", "Voice rooms", "Join a lobby to get your own voice room; owner controls; empty rooms are removed.",
                    List.of("voice"), Permission.MANAGE_CHANNEL, Permission.VOICE_MOVE_OTHERS, Permission.MANAGE_PERMISSIONS),
            def("statusboard", "Status boards", "A self-updating status message and counter channels.",
                    List.of("statusboard"), Permission.MANAGE_CHANNEL)
    );

    private CommunityModules() { }

    private static Def def(String id, String name, String description, List<String> commands, Permission... extra) {
        Set<Permission> perms = EnumSet.copyOf(POST);
        perms.addAll(List.of(extra));
        return new Def(id, name, description, commands, perms);
    }

    public static Def find(String id) {
        for (Def d : ALL) if (d.id().equals(id)) return d;
        return null;
    }

    /** The permissions in {@code needed} that {@code has} lacks, in Discord's order. */
    public static Set<Permission> missing(Set<Permission> needed, Set<Permission> has) {
        if (has.contains(Permission.ADMINISTRATOR)) return EnumSet.noneOf(Permission.class);
        Set<Permission> out = EnumSet.noneOf(Permission.class);
        for (Permission p : needed) if (!has.contains(p)) out.add(p);
        return out;
    }
}
