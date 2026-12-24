package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPickupArrowEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Locale;

/**
 * What players in a match may do, and who may build in an arena. Nothing they hold in here may leave the arena, because
 * their own items come back afterwards: no dropping, no containers, no item frames and only the commands on the list.
 */
final class ArenaListener implements Listener {

    private final ArenasModule arenas;

    ArenaListener(ArenasModule arenas) {
        this.arenas = arenas;
    }

    private Match of(Entity e) {
        return e instanceof Player p ? arenas.matchOf(p.getUniqueId()) : null;
    }

    private void stop(Cancellable e, Entity who) {
        if (of(who) != null) e.setCancelled(true);
    }

    // ---- fighting

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;
        return damager instanceof Projectile shot && shot.getShooter() instanceof Player p ? p : null;
    }

    /** Runs late and also for cancelled events: in here only the game decides, not PvP settings or protected land. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        Player by = e instanceof EntityDamageByEntityEvent hit ? attacker(hit.getDamager()) : null;
        Match match = of(e.getEntity());
        if (match == null) {
            if (by != null && of(by) != null) e.setCancelled(true); // players in a match hurt nobody outside
            return;
        }
        Player victim = (Player) e.getEntity();
        if (by != null && by != victim) {
            if (of(by) != match) {
                e.setCancelled(true);
                return;
            }
            if (match.arena.game == GameKind.HIDESEEK) {
                e.setCancelled(true);
                match.found(by, victim);
                return;
            }
            if (!match.mayHit(by, victim)) {
                e.setCancelled(true);
                return;
            }
            e.setCancelled(false);
            if (match.arena.game == GameKind.SUMO) {
                e.setDamage(0); // the push stays
                return;
            }
        }
        boolean lethal = e.getFinalDamage() >= victim.getHealth();
        if (!match.hurts(victim)) {
            e.setCancelled(true);
            if (lethal || e.getCause() == EntityDamageEvent.DamageCause.VOID) match.lethal(victim, null);
        } else if (lethal && !e.isCancelled()) {
            e.setCancelled(true);
            match.lethal(victim, by);
        }
    }

    /** Something killed them without going through damage: they are out, not dead. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        Match match = of(e.getEntity());
        if (match == null) return;
        e.setCancelled(true);
        e.getDrops().clear();
        e.setDroppedExp(0);
        match.lethal(e.getEntity(), null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSplash(PotionSplashEvent e) {
        Player by = e.getPotion().getShooter() instanceof Player p ? p : null;
        Match match = by == null ? null : of(by);
        for (var target : e.getAffectedEntities()) {
            Match theirs = of(target);
            if (theirs != match) e.setIntensity(target, 0);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCloud(AreaEffectCloudApplyEvent e) {
        Match match = e.getEntity().getSource() instanceof Player p ? of(p) : null;
        e.getAffectedEntities().removeIf(t -> of(t) != match);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onHunger(FoodLevelChangeEvent e) {
        stop(e, e.getEntity());
    }

    // ---- items stay where they are

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPickup(EntityPickupItemEvent e) {
        stop(e, e.getEntity());
    }

    /** A hopper must not swallow a flag. */
    @EventHandler(priority = EventPriority.LOW)
    public void onHopper(InventoryPickupItemEvent e) {
        if (Flag.is(e.getItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onArrow(PlayerPickupArrowEvent e) {
        // Also for those outside: an arrow shot in a match was never paid for.
        if (of(e.getPlayer()) != null || e.getArrow().getShooter() instanceof Player p && of(p) != null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onOpen(InventoryOpenEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntity(PlayerInteractEntityEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onStand(PlayerArmorStandManipulateEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFill(PlayerBucketFillEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEmpty(PlayerBucketEmptyEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onUse(PlayerInteractEvent e) {
        Match match = of(e.getPlayer());
        Block block = e.getClickedBlock();
        if (match == null || block == null) return;
        if (e.getAction() == Action.LEFT_CLICK_BLOCK) match.hitBlock(e.getPlayer(), block);
        // With empty hands doors and buttons work; with an item in hand it could end up in a pot, a stand or a composter.
        else if (e.getItem() != null || !match.plays(e.getPlayer().getUniqueId())) e.setUseInteractedBlock(Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        if (of(e.getPlayer()) == null && !arenas.keeper().busy(e.getPlayer())) return;
        String word = e.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        if (arenas.allowsCommand(word)) return;
        e.setCancelled(true);
        Msg.err(e.getPlayer(), "Not during a match. /arena leave takes you out.");
    }

    /** Whoever goes to play somewhere else does not wait any more. */
    @EventHandler
    public void onWorld(org.bukkit.event.player.PlayerChangedWorldEvent e) {
        if (of(e.getPlayer()) == null && !arenas.keeper().busy(e.getPlayer())) arenas.wentAway(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        arenas.gone(e.getPlayer());
    }

    // ---- the arena itself

    private void guard(Cancellable e, Player p, Block b) {
        if (of(p) != null) {
            e.setCancelled(true);
        } else if (arenas.guarded(b) && !p.hasPermission(ArenasModule.ADMIN)) {
            e.setCancelled(true);
            Msg.err(p, "This is an arena.");
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onBreak(BlockBreakEvent e) {
        guard(e, e.getPlayer(), e.getBlock());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPlace(BlockPlaceEvent e) {
        guard(e, e.getPlayer(), e.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(arenas::guarded);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(arenas::guarded);
    }
}
