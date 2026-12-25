package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.TNTPrimeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.function.Predicate;

/**
 * Worlds where nothing may explode: TNT can be placed as a block but not lit, not by fire, redstone or a dispenser, and
 * a minecart with TNT does not even appear. Whatever still explodes breaks nothing. Main thread.
 */
public final class BlastGuard implements Listener {

    private final Predicate<World> quiet;

    /** @param quiet a world without explosions */
    public BlastGuard(Predicate<World> quiet) {
        this.quiet = quiet;
    }

    private boolean stop(World world, Cancellable e) {
        if (!quiet.test(world)) return false;
        e.setCancelled(true);
        return true;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onLight(TNTPrimeEvent e) {
        if (stop(e.getBlock().getWorld(), e) && e.getPrimingEntity() instanceof Player p) tell(p);
    }

    /** Dispensers and minecarts with TNT in them, before the item is gone. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent e) {
        if (explosive(e.getItem().getType())) stop(e.getBlock().getWorld(), e);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPlaceCart(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || b == null || !quiet.test(b.getWorld())) return;
        // An anchor explodes outside the Nether, and a crystal at the first knock.
        boolean anchor = b.getType() == Material.RESPAWN_ANCHOR && b.getWorld().getEnvironment() != World.Environment.NETHER;
        boolean item = e.getItem() != null && (e.getItem().getType() == Material.TNT_MINECART || e.getItem().getType() == Material.END_CRYSTAL);
        if (!anchor && !item) return;
        e.setCancelled(true);
        tell(e.getPlayer());
    }

    /** What came to be in another way, such as a command block or a mob spawner. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpawn(EntitySpawnEvent e) {
        if (e.getEntity() instanceof TNTPrimed || e.getEntity() instanceof ExplosiveMinecart) stop(e.getLocation().getWorld(), e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPrime(ExplosionPrimeEvent e) {
        stop(e.getEntity().getWorld(), e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        stop(e.getLocation().getWorld(), e);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent e) {
        stop(e.getBlock().getWorld(), e);
    }

    private static boolean explosive(Material m) {
        return m == Material.TNT || m == Material.TNT_MINECART;
    }

    private static void tell(Player p) {
        p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize(Msg.tr(p, "§cExplosions are off in this world.")));
    }
}
