package com.mcserver.discordbot.game.mod;

import com.mcserver.discordbot.game.util.Msg;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * Applies {@link ModService} to what players do: loads a player's standing before they can chat, tells them about
 * it on join, stops a muted player from chatting and from the configured message commands, and enforces a freeze
 * (no leaving the block, no going up, no commands except the allowed ones, no breaking, placing, interacting or
 * attacking). All decisions are in {@link ModRules} and {@link ModService}; this class only reads events.
 *
 * <p>Muted chat is cancelled on Paper's {@link AsyncChatEvent} at the earliest priority, so the chat bridge's
 * {@code MONITOR}, {@code ignoreCancelled} listener never relays it to Discord. The two command lists are read
 * through suppliers on every use, so {@code /minecord reload} applies without re-registering anything.
 */
public final class ModListener implements Listener {

    private static final String FROZEN_TEXT = "You are frozen. A staff member will talk to you.";

    private final Plugin plugin;
    private final ModService mod;
    private final Supplier<List<String>> mutedBlockedCommands;
    private final Supplier<List<String>> frozenAllowedCommands;
    private final ModRules.Throttle frozenNotices = new ModRules.Throttle(ModRules.NOTICE_GAP_MILLIS);

    public ModListener(Plugin plugin, ModService mod, Supplier<List<String>> mutedBlockedCommands,
                       Supplier<List<String>> frozenAllowedCommands) {
        this.plugin = plugin;
        this.mod = mod;
        this.mutedBlockedCommands = mutedBlockedCommands;
        this.frozenAllowedCommands = frozenAllowedCommands;
    }

    /**
     * Loads the standing of players who are already online (the module was switched on while they were playing).
     * Runs off the main thread; a failed read is logged and that player reads as not muted until they rejoin.
     */
    public void loadOnline(Collection<? extends Player> players) {
        List<UUID> ids = players.stream().map(Player::getUniqueId).toList();
        if (ids.isEmpty()) return;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            for (UUID id : ids) loadLogged(id);
        });
    }

    private void loadLogged(UUID id) {
        try {
            mod.load(id);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Could not read the punishments of " + id
                    + "; they are treated as not muted until they rejoin", e);
        }
    }

    // ---- standing -----------------------------------------------------------------------------------------------

    /** MONITOR: only load for a login that is really going ahead. May block, this event is off the main thread. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        loadLogged(event.getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        for (String line : mod.joinNotice(player.getUniqueId())) Msg.err(player, line);
        if (mod.isFrozen(player.getUniqueId())) Msg.err(player, FROZEN_TEXT);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        mod.unload(id); // a freeze is kept on purpose: logging out must not end it
        frozenNotices.forget(id);
    }

    // ---- mute ---------------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        mod.activeMute(player.getUniqueId()).ifPresent(mute -> {
            event.setCancelled(true);
            Msg.err(player, ModView.muteNotice(mute, nowSeconds()));
        });
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        String line = event.getMessage();
        if (mod.isFrozen(id) && ModRules.frozenBlocks(line, frozenAllowedCommands.get())) {
            event.setCancelled(true);
            tellFrozen(player);
            return;
        }
        if (ModRules.mutedBlocks(line, mutedBlockedCommands.get())) {
            mod.activeMute(id).ifPresent(mute -> {
                event.setCancelled(true);
                Msg.err(player, ModView.muteNotice(mute, nowSeconds()));
            });
        }
    }

    // ---- freeze -------------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getTo() == null) return;
        Player player = event.getPlayer();
        if (!mod.isFrozen(player.getUniqueId())) return;
        var from = event.getFrom();
        var to = event.getTo();
        if (ModRules.freezeBlocksMove(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ())) {
            event.setCancelled(true);
            tellFrozen(player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        stopIfFrozen(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        stopIfFrozen(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        stopIfFrozen(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player attacker) stopIfFrozen(attacker, event);
    }

    private void stopIfFrozen(Player player, org.bukkit.event.Cancellable event) {
        if (!mod.isFrozen(player.getUniqueId())) return;
        event.setCancelled(true);
        tellFrozen(player);
    }

    private void tellFrozen(Player player) {
        if (frozenNotices.ready(player.getUniqueId(), System.currentTimeMillis())) Msg.err(player, FROZEN_TEXT);
    }

    private static long nowSeconds() {
        return System.currentTimeMillis() / 1000;
    }
}
