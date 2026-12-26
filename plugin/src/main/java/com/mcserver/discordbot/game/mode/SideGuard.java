package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.game.teleport.SafeLocation;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/** Keeps players and things out of a closed Nether or End, by portal, command or anything else. Main thread only. */
public final class SideGuard implements Listener {

    public static final String BYPASS = "cubora.mainrules.bypass";
    private static final long QUIET_MS = 3000;
    private static final int RING = 4;

    /** Why the Nether or the End of the game world that {@code any} belongs to is closed, or null when it is open. */
    public interface Rule {
        String closed(World any, World.Environment side);
    }

    private final Plugin plugin;
    private final Rule rule;
    private final Predicate<Player> exempt;
    private final Function<Player, Location> out;
    private final Map<UUID, Long> told = new HashMap<>();

    /** @param exempt who is in a match @param out where somebody goes who is inside while it closes */
    public SideGuard(Plugin plugin, Rule rule, Predicate<Player> exempt, Function<Player, Location> out) {
        this.plugin = plugin;
        this.rule = rule;
        this.exempt = exempt;
        this.out = out;
    }

    private String closed(Player p, World world, World.Environment side) {
        if (side != World.Environment.NETHER && side != World.Environment.THE_END || p.hasPermission(BYPASS) || exempt.test(p)) return null;
        return rule.closed(world, side);
    }

    private void tell(Player p, String why) {
        long now = System.currentTimeMillis();
        Long last = told.get(p.getUniqueId());
        if (last != null && now - last < QUIET_MS) return; // a portal asks again and again
        told.put(p.getUniqueId(), now);
        Msg.err(p, why);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent e) {
        World from = e.getFrom().getWorld();
        boolean end = e.getCause() == PlayerTeleportEvent.TeleportCause.END_PORTAL;
        if (!end && e.getCause() != PlayerTeleportEvent.TeleportCause.NETHER_PORTAL) return;
        World.Environment side = end ? World.Environment.THE_END : World.Environment.NETHER;
        if (from.getEnvironment() == side) return; // the way out is always open
        Player p = e.getPlayer();
        String why = closed(p, from, side);
        if (why == null) return;
        e.setCancelled(true);
        tell(p, why);
        // Below the portal to the End there is lava: whoever stands in it is put beside it.
        if (end) Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && !p.isDead() && p.getWorld() == from) p.teleport(beside(p));
        });
    }

    private Location beside(Player p) {
        Location at = p.getLocation();
        for (int far = 1; far <= RING; far++) {
            for (int y = 0; y <= 2; y++) {
                for (int x = -far; x <= far; x++) {
                    for (int z = -far; z <= far; z++) {
                        if (Math.max(Math.abs(x), Math.abs(z)) != far) continue;
                        Location spot = at.getBlock().getRelative(x, y, z).getLocation().add(0.5, 0, 0.5).setDirection(at.getDirection());
                        if (SafeLocation.isSafe(spot)) return spot;
                    }
                }
            }
        }
        return out.apply(p);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEntityPortal(EntityPortalEvent e) {
        World from = e.getFrom().getWorld();
        if (from.getEnvironment() != World.Environment.NORMAL) return;
        Block at = e.getFrom().getBlock();
        boolean end = e.getTo() != null && e.getTo().getWorld() != null ? e.getTo().getWorld().getEnvironment() == World.Environment.THE_END
                : at.getType() == Material.END_PORTAL || at.getRelative(0, -1, 0).getType() == Material.END_PORTAL;
        if (rule.closed(from, end ? World.Environment.THE_END : World.Environment.NETHER) != null) e.setCancelled(true);
    }

    /** Homes, requests and every other command that leads there. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (e instanceof PlayerPortalEvent || e.getTo() == null || e.getTo().getWorld() == e.getFrom().getWorld()) return;
        String why = closed(e.getPlayer(), e.getTo().getWorld(), e.getTo().getWorld().getEnvironment());
        if (why == null) return;
        e.setCancelled(true);
        tell(e.getPlayer(), why);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        told.remove(e.getPlayer().getUniqueId());
    }

    /** Brings out who is inside. Call it from time to time. */
    public void sweep() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isDead()) continue;
            String why = closed(p, p.getWorld(), p.getWorld().getEnvironment());
            if (why == null) continue;
            tell(p, why);
            p.leaveVehicle();
            p.setFallDistance(0);
            p.teleport(out.apply(p));
        }
    }
}
