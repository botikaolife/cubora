package com.mcserver.discordbot.game.protect;

import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Applies {@link ProtectService} to what players do near a world's spawn: breaking, placing and using blocks. The
 * spawn block is read from the world on every event, so {@code /setworldspawn} takes effect at once. Only players
 * are checked: explosions, pistons, fluids and mobs are not covered by design.
 */
public final class ProtectListener implements Listener {

    public static final String BYPASS_PERMISSION = "cubora.protection.bypass";

    private final ProtectService service;

    private java.util.function.Function<String, Integer> radius = world -> null;

    private java.util.function.Predicate<org.bukkit.World> elsewhere = world -> false;

    public ProtectListener(ProtectService service) {
        this.service = service;
    }

    /** @param radius the radius chosen for a world, or null for the usual one */
    public void radius(java.util.function.Function<String, Integer> radius) {
        this.radius = radius;
    }

    /** @param guarded worlds that something else protects, such as the lobby: no spawn protection on top there */
    public void leaveAlone(java.util.function.Predicate<org.bukkit.World> guarded) {
        elsewhere = guarded;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        check(event, event.getPlayer(), event.getBlock(), ProtectAction.BREAK);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        check(event, event.getPlayer(), event.getBlock(), ProtectAction.PLACE);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null) return;
        check(event, event.getPlayer(), clicked, ProtectAction.INTERACT);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        service.forget(event.getPlayer().getUniqueId());
    }

    private void check(Cancellable event, Player player, Block block, ProtectAction action) {
        if (elsewhere.test(block.getWorld())) return;
        Location spawn = block.getWorld().getSpawnLocation();
        Integer own = radius.apply(block.getWorld().getName());
        boolean refused = service.refuses(own == null ? service.settings().radius() : own, action, block.getWorld().getName(), spawn.getBlockX(), spawn.getBlockZ(),
                block.getX(), block.getZ(), player.hasPermission(BYPASS_PERMISSION));
        if (!refused) return;
        event.setCancelled(true);
        if (service.shouldNotify(player.getUniqueId(), System.currentTimeMillis())) {
            Msg.err(player, ProtectView.refusal(action));
        }
    }
}
