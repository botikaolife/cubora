package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.bridge.ChatBridge;
import java.awt.Color;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.UserSnowflake;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

/**
 * Makes Minecraft operators real Discord administrators: a role of the bot's own, given to the linked account of
 * every OP and taken back when the OP or the link ends. Only roles the bot gave are ever taken away. It works only
 * while the server checks Minecraft accounts, because otherwise anyone could join under an operator's name.
 */
final class OpAdmin {

    static final String SWITCH = "ranksync.op-admin";
    static final String ROLE_NAME = "Minecraft Admin";
    private static final String ROLE_KEY = "ops.role-id";
    private static final String GIVEN_KEY = "ops.given";

    private final CrossContext ctx;
    private final Set<String> warned = new LinkedHashSet<>();

    OpAdmin(CrossContext ctx) {
        this.ctx = ctx;
    }

    /** Community timer thread. */
    void tick() {
        JDA jda = ctx.connected();
        if (jda == null || !ctx.running(CrossModules.RANKSYNC)) return;
        boolean on = ctx.setting(SWITCH);
        record Server(boolean checksAccounts, List<UUID> ops) { }
        Server server = ctx.bridge.callSyncBlocking(() -> new Server(Bukkit.getOnlineMode(),
                Bukkit.getOperators().stream().map(OfflinePlayer::getUniqueId).toList()));
        if (on && !server.checksAccounts() && warned.add("offline")) {
            ctx.warn.accept("Operators are not made Discord admins: the server does not check accounts (online-mode=false), so anyone could use an operator's name.");
        }
        Set<String> wanted = new LinkedHashSet<>();
        if (on && server.checksAccounts()) {
            for (UUID op : server.ops()) {
                String discordId = ctx.links.getDiscordId(op);
                if (discordId != null) wanted.add(discordId);
            }
        }
        for (Guild guild : jda.getGuilds()) {
            String g = guild.getId();
            // Only a Discord server this Minecraft server is connected to: the bot may have been invited elsewhere too.
            boolean connected = !ctx.config.text(g, "setup.choices", "").isBlank() || !ctx.config.id(g, ChatBridge.SETTING_KEY).isEmpty();
            if (ctx.modules.isOn(g, CrossModules.RANKSYNC)) keep(guild, connected ? wanted : Set.of());
        }
    }

    private void keep(Guild guild, Set<String> wanted) {
        String g = guild.getId();
        Set<String> given = split(ctx.config.text(g, GIVEN_KEY, ""));
        if (wanted.isEmpty() && given.isEmpty()) return;
        String stored = ctx.config.id(g, ROLE_KEY);
        Role role = stored.isEmpty() ? null : guild.getRoleById(stored);
        if (role == null) {
            given.clear();
            List<String> here = present(guild, wanted);
            if (here.isEmpty()) return;
            if (!guild.getSelfMember().hasPermission(Permission.ADMINISTRATOR)) {
                if (warned.add(g)) ctx.warn.accept("Operators are not made admins on " + guild.getName() + ": the bot is not Administrator there.");
                return;
            }
            role = guild.createRole().setName(ROLE_NAME).setColor(new Color(0xc0392b))
                    .setPermissions(Permission.ADMINISTRATOR).setMentionable(false)
                    .reason("Minecraft operators").complete();
            ctx.config.set(g, ROLE_KEY, role.getId());
        }
        if (!guild.getSelfMember().canInteract(role)) return;
        List<String> now = new ArrayList<>();
        for (String id : given) {
            if (wanted.contains(id)) {
                now.add(id);
            } else if (CrossContext.member(guild, id).member() != null) {
                guild.removeRoleFromMember(UserSnowflake.fromId(id), role).reason("No longer a linked operator").complete();
                ctx.auditSync(guild, "ops.role-remove", id, role.getName());
            }
        }
        for (String id : wanted) {
            var member = CrossContext.member(guild, id).member();
            if (member == null || member.getRoles().contains(role)) continue;
            guild.addRoleToMember(member, role).reason("Minecraft operator").complete();
            now.add(id);
            ctx.auditSync(guild, "ops.role-add", id, role.getName());
        }
        ctx.config.set(g, GIVEN_KEY, String.join(",", now));
    }

    private static List<String> present(Guild guild, Set<String> ids) {
        return ids.stream().filter(id -> CrossContext.member(guild, id).member() != null).toList();
    }

    static Set<String> split(String stored) {
        Set<String> out = new LinkedHashSet<>();
        if (stored != null) for (String id : stored.split(",")) if (!id.isBlank()) out.add(id.strip());
        return out;
    }
}
