package com.mcserver.discordbot.linking;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.UserSnowflake;

import java.util.Collection;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The optional "Linked" role: given to members who linked a Minecraft account, taken away when they unlink.
 * Which role it is comes from {@code linked.role-id} in config.yml, or from a per-server choice made with
 * {@code /linkedrole} or {@code /setup} (the per-server choice wins).
 *
 * Everything here is best effort: if the bot cannot manage the role (missing Manage Roles, or the role sits
 * above the bot's own) it quietly does nothing; {@link #problem} says why so commands can tell the admin.
 */
public class LinkedRoleService {

    private final Supplier<JDA> jda;
    private final Function<String, String> roleIdFor;

    /** @param roleIdFor guild id -> role id, or blank when there is no Linked role */
    public LinkedRoleService(Supplier<JDA> jda, Function<String, String> roleIdFor) {
        this.jda = jda;
        this.roleIdFor = roleIdFor;
    }

    /** The configured Linked role of this guild, or null if none is set or it was deleted. */
    public Role resolve(Guild guild) {
        String id = roleIdFor.apply(guild.getId());
        if (id == null || id.isBlank()) return null;
        return guild.getRoleById(id);
    }

    /** Why the bot cannot hand out this role, or null if it can. */
    public static String problem(Guild guild, Role role) {
        Member self = guild.getSelfMember();
        if (role.isPublicRole()) return "that is the @everyone role";
        if (role.isManaged()) return "that role is managed by an integration";
        if (!self.hasPermission(Permission.MANAGE_ROLES)) return "I need the Manage Roles permission";
        if (!self.canInteract(role)) return "my highest role has to sit above " + role.getName() + " in Server Settings > Roles";
        return null;
    }

    /** Gives the Linked role in every server the user shares with the bot. */
    public void grant(String discordId) {
        JDA api = jda.get();
        if (api == null) return;
        for (Guild guild : api.getGuilds()) grantIn(guild, discordId);
    }

    /** Takes the Linked role away in every server the user shares with the bot. */
    public void revoke(String discordId) {
        JDA api = jda.get();
        if (api == null) return;
        for (Guild guild : api.getGuilds()) revokeIn(guild, discordId);
    }

    public void grantIn(Guild guild, String discordId) {
        Role role = resolve(guild);
        if (role == null || problem(guild, role) != null) return;
        guild.retrieveMemberById(discordId).queue(member -> {
            if (member.getRoles().contains(role)) return;
            guild.addRoleToMember(UserSnowflake.fromId(discordId), role).queue(ok -> { }, err -> { });
        }, err -> { /* not a member of this guild */ });
    }

    public void revokeIn(Guild guild, String discordId) {
        Role role = resolve(guild);
        if (role == null || problem(guild, role) != null) return;
        guild.retrieveMemberById(discordId).queue(member -> {
            if (!member.getRoles().contains(role)) return;
            guild.removeRoleFromMember(UserSnowflake.fromId(discordId), role).queue(ok -> { }, err -> { });
        }, err -> { /* not a member of this guild */ });
    }

    /** Gives the role to every listed linked user (used by {@code /linkedrole sync}). Returns how many requests were queued. */
    public int syncAll(Guild guild, Collection<String> linkedDiscordIds) {
        Role role = resolve(guild);
        if (role == null || problem(guild, role) != null) return 0;
        for (String id : linkedDiscordIds) grantIn(guild, id);
        return linkedDiscordIds.size();
    }
}
