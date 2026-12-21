package com.mcserver.discordbot.guild;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;

import java.util.List;

/**
 * Who counts as staff for the community modules: a member with Manage Server (Administrators have it), or with one
 * of the server's staff roles ({@code staff.role-ids}, set with {@code /modules staffrole}; the older ticket staff
 * role counts too). Checked when the action runs, never only when a button was posted.
 */
public final class Staff {

    public static final String ROLES_KEY = "staff.role-ids";
    public static final String LEGACY_TICKET_ROLE = "ticket-staff-role-id";

    private Staff() { }

    public static boolean isStaff(Member member, GuildConfig config) {
        if (member == null) return false;
        if (member.hasPermission(Permission.MANAGE_SERVER)) return true;
        List<String> ids = staffRoleIds(member.getGuild().getId(), config);
        for (Role role : member.getRoles()) {
            if (ids.contains(role.getId())) return true;
        }
        return false;
    }

    public static List<String> staffRoleIds(String guildId, GuildConfig config) {
        List<String> ids = config.ids(guildId, ROLES_KEY);
        String legacy = config.id(guildId, LEGACY_TICKET_ROLE);
        if (!legacy.isEmpty() && !ids.contains(legacy)) ids.add(legacy);
        return ids;
    }

    /** Manage Server: needed to change a module's settings. */
    public static boolean isManager(Member member) {
        return member != null && member.hasPermission(Permission.MANAGE_SERVER);
    }

    /** May work on moderation cases: Moderate Members, Kick Members, Manage Server or a staff role. */
    public static boolean isModerator(Member member, GuildConfig config) {
        if (member == null) return false;
        if (isManager(member)) return true;
        return member.hasPermission(Permission.MODERATE_MEMBERS) || member.hasPermission(Permission.KICK_MEMBERS)
                || isStaff(member, config);
    }
}
