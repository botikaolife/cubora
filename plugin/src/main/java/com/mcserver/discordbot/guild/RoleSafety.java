package com.mcserver.discordbot.guild;

import com.mcserver.discordbot.community.CommunityRules;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;

import java.util.EnumSet;
import java.util.Set;

/**
 * Whether a role may be handed out by a button (verification, role menus, accepted applications). A self-service
 * role must never carry staff power, so roles with moderation or management permissions are refused even if the
 * person setting it up could give them by hand.
 */
public final class RoleSafety {

    /** Permissions a self-service role may not have. */
    public static final Set<Permission> DANGEROUS = EnumSet.of(Permission.ADMINISTRATOR, Permission.MANAGE_SERVER,
            Permission.MANAGE_ROLES, Permission.MANAGE_CHANNEL, Permission.MANAGE_PERMISSIONS, Permission.MANAGE_WEBHOOKS,
            Permission.BAN_MEMBERS, Permission.KICK_MEMBERS, Permission.MODERATE_MEMBERS, Permission.MESSAGE_MANAGE,
            Permission.MESSAGE_MENTION_EVERYONE, Permission.NICKNAME_MANAGE, Permission.VIEW_AUDIT_LOGS,
            Permission.MANAGE_GUILD_EXPRESSIONS, Permission.MANAGE_EVENTS, Permission.VOICE_MUTE_OTHERS,
            Permission.VOICE_DEAF_OTHERS, Permission.VOICE_MOVE_OTHERS, Permission.MANAGE_THREADS);

    private RoleSafety() { }

    /** The first dangerous permission in the set, or null. */
    public static Permission dangerous(Set<Permission> perms) {
        for (Permission p : DANGEROUS) if (perms.contains(p)) return p;
        return null;
    }

    /** Why the bot must not hand this role out from a button, or null when it may. */
    public static String problem(Role role) {
        if (role == null) return "That role no longer exists.";
        if (role.isPublicRole()) return "@everyone can't be handed out.";
        if (role.isManaged()) return role.getName() + " is managed by an integration and can't be handed out.";
        Permission bad = dangerous(role.getPermissions());
        if (bad != null) return role.getName() + " has the " + bad.getName() + " permission; self-service roles can't carry staff power.";
        Member self = role.getGuild().getSelfMember();
        if (!self.hasPermission(Permission.MANAGE_ROLES)) return "I need the Manage Roles permission.";
        if (!self.canInteract(role)) return "My highest role must be above " + role.getName() + ".";
        return null;
    }

    /** {@link #problem} plus: the person setting it up must be able to give the role themselves. */
    public static String setupProblem(Member invoker, Role role) {
        String problem = problem(role);
        if (problem != null) return problem;
        String invokerProblem = CommunityRules.assignProblem(invoker.hasPermission(Permission.MANAGE_ROLES), invoker.canInteract(role));
        return invokerProblem == null ? null : "You can't set that up: " + invokerProblem + ".";
    }
}
