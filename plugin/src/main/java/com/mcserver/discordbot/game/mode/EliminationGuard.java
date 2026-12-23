package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.function.Predicate;

/**
 * Makes players spectators when hearts or lives run out, and lets them back in. The player carries a mark naming the
 * module that did it. This listener is shared and always on, like the delivery box: someone who was eliminated and
 * joins after the module was switched off must not stay a spectator for ever.
 */
public final class EliminationGuard implements Listener {

    private final NamespacedKey key;
    private final Predicate<String> running;

    public EliminationGuard(Plugin plugin, Predicate<String> moduleRunning) {
        this.key = new NamespacedKey(plugin, "eliminated_by");
        this.running = moduleRunning;
    }

    public boolean isOut(Player player) {
        return player.getPersistentDataContainer().has(key, PersistentDataType.STRING);
    }

    boolean isOutBy(Player player, String moduleId) {
        return moduleId.equals(player.getPersistentDataContainer().get(key, PersistentDataType.STRING));
    }

    public void eliminate(Player player, String moduleId) {
        player.getPersistentDataContainer().set(key, PersistentDataType.STRING, moduleId);
        if (player.getGameMode() != GameMode.SPECTATOR) player.setGameMode(GameMode.SPECTATOR);
    }

    /** Back to the server's normal game mode at the main spawn. Does nothing for a player who was not eliminated. */
    public void release(Player player) {
        if (!isOut(player)) return;
        letGo(player);
        player.setFallDistance(0);
        Location spawn = worldSpawn.apply(player);
        player.teleport(spawn != null ? spawn : Bukkit.getWorlds().get(0).getSpawnLocation().add(0.5, 0, 0.5));
        Msg.ok(player, "You are back in the game.");
    }

    /** For someone who went to a world where they are not out: they stay where they are. */
    void letGo(Player player) {
        if (!isOut(player)) return;
        player.getPersistentDataContainer().remove(key);
        GameMode normal = Bukkit.getDefaultGameMode();
        player.setGameMode(normal == GameMode.SPECTATOR ? GameMode.SURVIVAL : normal);
    }

    /** The spawn of the world a player is in, or null for the server's own. */
    public void worldSpawn(java.util.function.Function<Player, Location> rule) {
        worldSpawn = rule;
    }

    private java.util.function.Function<Player, Location> worldSpawn = p -> null;

    @EventHandler(priority = EventPriority.LOW)
    public void onJoin(PlayerJoinEvent event) {
        String by = event.getPlayer().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (by != null && !running.test(by)) release(event.getPlayer());
    }
}
