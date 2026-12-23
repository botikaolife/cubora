package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.game.rank.RankLimits;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Minecraft half of rank sync. Main thread only. Ranks and permissions from Discord are given with one temporary
 * attachment per online player: nothing is written to a permissions plugin, and everything is gone when the player
 * leaves or the module stops. Teams are the server's own scoreboard teams.
 */
public final class RankGrants implements Listener {

    /** What an online player has without counting our own grants. */
    public record Snapshot(UUID uuid, String name, Set<String> rankPermissions, Set<String> teams) { }

    private final Plugin plugin;
    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();

    public RankGrants(Plugin plugin) {
        this.plugin = plugin;
    }

    /** {@code only} null = everyone online. */
    public List<Snapshot> snapshot(Collection<UUID> only, Set<String> rankPermissions, Set<String> teamNames) {
        List<Snapshot> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (only != null && !only.contains(p.getUniqueId())) continue;
            Set<String> ranks = new HashSet<>();
            for (String node : rankPermissions) if (hasWithoutUs(p, node)) ranks.add(node);
            Set<String> teams = new HashSet<>();
            for (String name : teamNames) {
                Team team = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(name);
                if (team != null && team.hasEntry(p.getName())) teams.add(name);
            }
            out.add(new Snapshot(p.getUniqueId(), p.getName(), ranks, teams));
        }
        return out;
    }

    /** Lifts our own grant for a moment so only what the server's permissions say is read. */
    private boolean hasWithoutUs(Player p, String node) {
        PermissionAttachment ours = attachments.get(p.getUniqueId());
        boolean granted = ours != null && ours.getPermissions().containsKey(node);
        if (granted) ours.unsetPermission(node);
        try {
            return RankLimits.holder(p::isPermissionSet, p::hasPermission).test(node);
        } finally {
            if (granted) ours.setPermission(node, true);
        }
    }

    /** Makes our attachment hold exactly these permissions. */
    public void apply(UUID uuid, Set<String> nodes) {
        Player p = Bukkit.getPlayer(uuid);
        if (p == null) return;
        PermissionAttachment ours = attachments.get(uuid);
        Set<String> have = ours == null ? Set.of() : new HashSet<>(ours.getPermissions().keySet());
        if (have.equals(nodes)) return;
        if (ours == null) {
            ours = p.addAttachment(plugin);
            attachments.put(uuid, ours);
        }
        for (String old : have) if (!nodes.contains(old)) ours.unsetPermission(old);
        for (String node : nodes) if (!have.contains(node)) ours.setPermission(node, true);
        p.updateCommands();
    }

    /** The permissions we give this player now. */
    public Set<String> granted(UUID uuid) {
        PermissionAttachment ours = attachments.get(uuid);
        return ours == null ? Set.of() : Set.copyOf(ours.getPermissions().keySet());
    }

    /** Adds the player to a team or takes them out. False when the team no longer exists. */
    public boolean team(String teamName, String playerName, boolean member) {
        Team team = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(teamName);
        if (team == null) return false;
        if (member) team.addEntry(playerName);
        else team.removeEntry(playerName);
        return true;
    }

    public void clear() {
        for (Map.Entry<UUID, PermissionAttachment> e : attachments.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) {
                p.removeAttachment(e.getValue());
                p.updateCommands();
            }
        }
        attachments.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        attachments.remove(event.getPlayer().getUniqueId()); // Bukkit drops the attachment with the player
    }
}
