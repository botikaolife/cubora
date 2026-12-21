package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.guild.RoleSafety;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.UserSnowflake;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleAddEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRoleRemoveEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps mapped ranks, scoreboard teams and role permissions in step for linked players. It looks at one player when
 * they join, when a role of theirs changes and when their link changes, and at everyone online once a minute. All
 * looks run on the community timer thread, one after another, so two looks never race.
 *
 * <p>A player who is offline is not touched; what changed meanwhile is worked out when they join. When Discord can't
 * be asked, nothing is taken away.
 */
public final class RankSync extends ListenerAdapter implements Listener {

    private final CrossContext ctx;
    private final RankSyncStore store;
    private final RankGrants grants;

    public RankSync(CrossContext ctx, RankSyncStore store, RankGrants grants) {
        this.ctx = ctx;
        this.store = store;
        this.grants = grants;
    }

    static String rankPermission(String rankId) {
        return "minecord.rank." + rankId.toLowerCase(java.util.Locale.ROOT);
    }

    // ---- triggers ----------------------------------------------------------------------------------------------------

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        soon(event.getPlayer().getUniqueId());
    }

    @Override
    public void onGuildMemberRoleAdd(GuildMemberRoleAddEvent event) {
        roleChanged(event.getGuild(), event.getMember());
    }

    @Override
    public void onGuildMemberRoleRemove(GuildMemberRoleRemoveEvent event) {
        roleChanged(event.getGuild(), event.getMember());
    }

    private void roleChanged(Guild guild, Member member) {
        if (!ctx.modules.isOn(guild.getId(), CrossModules.RANKSYNC)) return;
        String discordId = member.getId();
        ctx.tasks.later(1, () -> {
            UUID uuid = ctx.links.getUuidByDiscordId(discordId);
            if (uuid != null) sync(List.of(uuid));
        });
    }

    /** A link was made or removed. */
    public void linkChanged(String discordId) {
        if (!ctx.running(CrossModules.RANKSYNC)) return;
        ctx.tasks.later(1, () -> {
            UUID uuid = ctx.links.getUuidByDiscordId(discordId);
            if (uuid != null) sync(List.of(uuid));
            else tick(); // unlinked: the sweep takes back what the sync gave
        });
    }

    private void soon(UUID uuid) {
        ctx.tasks.later(1, () -> sync(List.of(uuid)));
    }

    public void tick() {
        sync(null);
    }

    // ---- one look ----------------------------------------------------------------------------------------------------

    /** Looks at these players, or everyone online when null. Returns how many players were looked at. */
    int sync(Collection<UUID> only) {
        JDA jda = ctx.connected();
        if (jda == null || !ctx.running(CrossModules.RANKSYNC)) return 0;
        sweep(jda);
        List<RankSyncStore.Mapping> mappings = store.mappings().stream()
                .filter(m -> ctx.modules.isOn(m.guildId(), CrossModules.RANKSYNC)).toList();
        List<RankSyncStore.RolePermission> permissions = !ctx.setting("ranksync.permissions") ? List.of()
                : store.permissions().stream().filter(p -> ctx.modules.isOn(p.guildId(), CrossModules.RANKSYNC)).toList();
        Set<String> rankNodes = new HashSet<>();
        Set<String> teams = new HashSet<>();
        for (RankSyncStore.Mapping m : mappings) {
            if (m.kind() == RankSyncStore.Kind.RANK) rankNodes.add(rankPermission(m.key()));
            else teams.add(m.key());
        }
        List<RankGrants.Snapshot> players = ctx.bridge.callSyncBlocking(() -> grants.snapshot(only, rankNodes, teams));
        for (RankGrants.Snapshot p : players) one(jda, p, mappings, permissions);
        return players.size();
    }

    private void one(JDA jda, RankGrants.Snapshot p, List<RankSyncStore.Mapping> mappings, List<RankSyncStore.RolePermission> permissions) {
        String discordId = ctx.links.getDiscordId(p.uuid());
        Set<String> nodes = new HashSet<>();
        List<Runnable> teamChanges = new ArrayList<>();
        if (discordId != null) {
            Set<String> guildIds = new LinkedHashSet<>();
            for (RankSyncStore.Mapping m : mappings) guildIds.add(m.guildId());
            for (RankSyncStore.RolePermission rp : permissions) guildIds.add(rp.guildId());
            for (String guildId : guildIds) {
                Guild guild = jda.getGuildById(guildId);
                CrossContext.Lookup lookup = guild == null ? new CrossContext.Lookup(false, null) : CrossContext.member(guild, discordId);
                if (!lookup.known()) {
                    keep(guildId, p, mappings, permissions, nodes);
                    continue;
                }
                Member member = lookup.member();
                for (RankSyncStore.Mapping m : mappings) {
                    if (m.guildId().equals(guildId)) map(guild, member, discordId, p, m, nodes, teamChanges);
                }
                if (member == null) continue;
                String allow = ctx.game.settings().get("ranksync.permission-allow");
                for (RankSyncStore.RolePermission rp : permissions) {
                    if (rp.guildId().equals(guildId) && member.getRoles().stream().anyMatch(r -> r.getId().equals(rp.roleId()))
                            && SyncRule.permissionProblem(rp.permission(), allow) == null) nodes.add(rp.permission());
                }
            }
        }
        Tasks.sync(ctx.plugin, () -> {
            grants.apply(p.uuid(), nodes);
            for (Runnable change : teamChanges) change.run();
        });
    }

    /** Discord can't be asked about this server right now: whatever it gave stays as it is. */
    private void keep(String guildId, RankGrants.Snapshot p, List<RankSyncStore.Mapping> mappings,
                      List<RankSyncStore.RolePermission> permissions, Set<String> nodes) {
        Set<String> have = ctx.bridge.callSyncBlocking(() -> grants.granted(p.uuid()));
        for (RankSyncStore.Mapping m : mappings) {
            if (m.guildId().equals(guildId) && m.kind() == RankSyncStore.Kind.RANK && have.contains(rankPermission(m.key()))) nodes.add(rankPermission(m.key()));
        }
        for (RankSyncStore.RolePermission rp : permissions) {
            if (rp.guildId().equals(guildId) && have.contains(rp.permission())) nodes.add(rp.permission());
        }
    }

    private void map(Guild guild, Member member, String discordId, RankGrants.Snapshot p, RankSyncStore.Mapping m,
                     Set<String> nodes, List<Runnable> teamChanges) {
        boolean team = m.kind() == RankSyncStore.Kind.TEAM;
        boolean mc = team ? p.teams().contains(m.key()) : p.rankPermissions().contains(rankPermission(m.key()));
        Role role = guild.getRoleById(m.roleId());
        if (role == null) return; // the role was deleted; /ranksync list says so
        if (member == null) {     // left the server: what Discord gave ends, Minecraft's own ranks stay
            SyncRule.State before = store.state(m.id(), p.uuid());
            if (team && mc && before != null && m.direction() == SyncRule.Direction.TO_MINECRAFT) {
                teamChanges.add(() -> grants.team(m.key(), p.name(), false));
            }
            store.forget(m.id(), p.uuid());
            return;
        }
        boolean dc = member.getRoles().contains(role);
        SyncRule.Decision d = SyncRule.decide(m.direction(), store.state(m.id(), p.uuid()), mc, dc, team);
        store.saveState(m.id(), p.uuid(), discordId, new SyncRule.State(mc, dc, d.member()));
        if (team) {
            if (d.minecraft() != mc) {
                teamChanges.add(() -> {
                    if (grants.team(m.key(), p.name(), d.minecraft())) {
                        ctx.game.audit().record("minecord-sync", d.minecraft() ? "team-join" : "team-leave", p.name(), m.key());
                    }
                });
            }
        } else if (d.minecraft() && !mc) {
            nodes.add(rankPermission(m.key()));
        }
        if (d.discord() != dc) setRole(guild, discordId, p, m, role, d.discord());
    }

    private void setRole(Guild guild, String discordId, RankGrants.Snapshot p, RankSyncStore.Mapping m, Role role, boolean give) {
        if (RoleSafety.problem(role) != null) return; // checked every time: the role's permissions may have changed
        UserSnowflake user = UserSnowflake.fromId(discordId);
        String action = give ? "ranksync.role-add" : "ranksync.role-remove";
        (give ? guild.addRoleToMember(user, role) : guild.removeRoleFromMember(user, role))
                .reason("Rank sync: " + m.kind().name().toLowerCase(java.util.Locale.ROOT) + " " + m.key()).queue(ok -> {
                    if (give) store.gaveRole(m.id(), p.uuid());
                    ctx.auditSync(guild, action, p.name(), role.getName());
                }, err -> { });
    }

    /** Takes back roles the sync gave to accounts that are no longer linked to that player. */
    private void sweep(JDA jda) {
        for (RankSyncStore.Orphan o : store.orphans()) {
            RankSyncStore.Mapping m = o.mapping();
            Guild guild = jda.getGuildById(m.guildId());
            if (guild == null) continue;
            Role role = guild.getRoleById(m.roleId());
            if (o.gaveRole() && role != null && RoleSafety.problem(role) == null) {
                guild.removeRoleFromMember(UserSnowflake.fromId(o.discordId()), role).reason("Rank sync: account unlinked").queue(
                        ok -> ctx.auditSync(guild, "ranksync.role-remove", o.discordId(), role.getName() + " (unlinked)"), err -> { });
            }
            if (m.kind() == RankSyncStore.Kind.TEAM && m.direction() == SyncRule.Direction.TO_MINECRAFT && o.member()) {
                String name = ctx.links.getUsername(o.uuid());
                if (name != null) Tasks.sync(ctx.plugin, () -> grants.team(m.key(), name, false));
            }
            store.forget(m.id(), o.uuid());
        }
    }
}
