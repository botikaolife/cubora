package com.mcserver.discordbot.game.teleport;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Names;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /warp /warps /setwarp /delwarp /spawn /setspawn, plus first-join and respawn at spawn. */
public final class WarpSpawnCommands implements CommandExecutor, TabCompleter, Listener {

    private final Plugin plugin;
    private final GameConfig config;
    private final WarpStore store;
    private final TeleportService teleports;

    public WarpSpawnCommands(Plugin plugin, GameConfig config, WarpStore store, TeleportService teleports) {
        this.plugin = plugin;
        this.config = config;
        this.store = store;
        this.teleports = teleports;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        boolean spawnCmd = name.equals("spawn") || name.equals("setspawn");
        if (spawnCmd ? !config.spawnEnabled() : !config.warpsEnabled()) {
            Msg.err(sender, "That feature is turned off on this server.");
            return true;
        }
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can use that.");
            return true;
        }
        switch (name) {
            case "spawn" -> spawn(player);
            case "setspawn" -> setSpawn(player);
            case "warp" -> warp(player, args);
            case "warps" -> warpList(player);
            case "setwarp" -> setWarp(player, args);
            case "delwarp" -> delWarp(player, args);
            default -> { return false; }
        }
        return true;
    }

    // ---- spawn

    /** The configured spawn, or the first world's own spawn point. */
    public Location spawnLocation() {
        SavedLocation saved = store.spawn();
        Location location = saved == null ? null : saved.toLocation();
        if (location != null) return location;
        return Bukkit.getWorlds().get(0).getSpawnLocation().add(0.5, 0, 0.5);
    }

    private java.util.function.Function<Player, Location> worldSpawn = p -> null;
    private java.util.function.Predicate<Player> setWorldSpawn = p -> false;

    /** For worlds with a spawn of their own: where it is, or null, and how to move it, false when it is not such a world. */
    public void worldSpawns(java.util.function.Function<Player, Location> spawn, java.util.function.Predicate<Player> set) {
        worldSpawn = spawn;
        setWorldSpawn = set;
    }

    private void spawn(Player player) {
        Location here = worldSpawn.apply(player);
        teleports.teleport(player, here != null ? here : spawnLocation(), "spawn", "spawn", true, null);
    }

    private void setSpawn(Player player) {
        if (!player.hasPermission("minecord.setspawn")) {
            Msg.err(player, "You don't have permission.");
            return;
        }
        if (setWorldSpawn.test(player)) {
            Msg.ok(player, "The spawn of this world is here now.");
            return;
        }
        store.setSpawn(SavedLocation.of(player.getLocation()));
        Msg.ok(player, "Server spawn set to your location.");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!config.spawnEnabled() || !config.bool("spawn.on-first-join", true) || player.hasPlayedBefore()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) player.teleportAsync(spawnLocation());
        }, 2L);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        if (!config.spawnEnabled() || !config.bool("spawn.on-respawn", false)) return;
        // Beds and anchors the player set up themselves still win.
        if (event.isBedSpawn() || event.isAnchorSpawn()) return;
        event.setRespawnLocation(spawnLocation());
    }

    // ---- warps

    private boolean mayUse(Player player, WarpStore.Warp warp) {
        if (!player.hasPermission("minecord.warp")) return false;
        if (!config.bool("warps.per-warp-permission", false)) return true;
        return player.hasPermission("minecord.warp." + warp.name().toLowerCase(Locale.ROOT)) || player.hasPermission("minecord.warp.*");
    }

    private List<WarpStore.Warp> usable(Player player) {
        List<WarpStore.Warp> out = new ArrayList<>();
        for (WarpStore.Warp w : store.all()) if (mayUse(player, w)) out.add(w);
        return out;
    }

    private void warp(Player player, String[] args) {
        if (args.length == 0) {
            warpList(player);
            return;
        }
        WarpStore.Warp warp = store.get(args[0]);
        if (warp == null || !mayUse(player, warp)) {
            Msg.err(player, "No warp called '" + args[0] + "'.");
            return;
        }
        go(player, warp);
    }

    private void go(Player player, WarpStore.Warp warp) {
        teleports.teleport(player, warp.location().toLocation(), "warp", "warp '" + warp.name() + "'", true, null);
    }

    private void warpList(Player player) {
        List<WarpStore.Warp> warps = usable(player);
        if (warps.isEmpty()) {
            Msg.err(player, "There are no warps yet.");
            return;
        }
        if (config.bool("warps.gui", true)) {
            List<MenuManager.Entry> entries = new ArrayList<>();
            for (WarpStore.Warp w : warps) {
                Material icon = Material.matchMaterial(w.icon());
                if (icon == null || !icon.isItem()) icon = Material.ENDER_PEARL;
                boolean missing = w.location().toLocation() == null;
                entries.add(new MenuManager.Entry(Items.make(missing ? Material.BARRIER : icon, 1, "§b" + w.name(), List.of(
                        "§7" + w.location().describe(),
                        missing ? "§cThis world no longer exists" : "§aClick to teleport")), click -> {
                    if (missing) return;
                    player.closeInventory();
                    go(player, w);
                }));
            }
            MenuManager.openPaged(player, "Warps", entries, 0);
            return;
        }
        Component line = Component.text(Msg.tr(player, "Warps") + " (" + warps.size() + "): ", NamedTextColor.GRAY);
        for (int i = 0; i < warps.size(); i++) {
            String n = warps.get(i).name();
            line = line.append(Component.text(n, NamedTextColor.AQUA).clickEvent(ClickEvent.runCommand("/warp " + n)));
            if (i < warps.size() - 1) line = line.append(Component.text(", ", NamedTextColor.DARK_GRAY));
        }
        player.sendMessage(line);
    }

    private void setWarp(Player player, String[] args) {
        if (!player.hasPermission("minecord.warp.set")) {
            Msg.err(player, "You don't have permission.");
            return;
        }
        if (args.length == 0 || !Names.isValid(args[0])) {
            Msg.err(player, "Usage: /setwarp <name> [icon material]  (letters, numbers, - and _, up to 24 characters)");
            return;
        }
        if (args[0].equalsIgnoreCase("set")) {
            // minecord.warp.set is the admin permission; a warp called "set" would share its per-warp node.
            Msg.err(player, "'set' is reserved. Pick another warp name.");
            return;
        }
        boolean exists = store.get(args[0]) != null;
        int max = config.integer("warps.max", 50);
        if (!exists && max > 0 && store.count() >= max) {
            Msg.err(player, "The server already has the maximum of " + max + " warps.");
            return;
        }
        store.set(args[0], SavedLocation.of(player.getLocation()), player.getUniqueId().toString());
        if (args.length > 1) {
            Material icon = Material.matchMaterial(args[1]);
            if (icon == null || !icon.isItem()) Msg.err(player, "'" + args[1] + "' isn't an item, so the icon was not changed.");
            else store.setIcon(args[0], icon.name());
        }
        Msg.ok(player, exists ? "Moved warp '" + args[0] + "' here." : "Warp '" + args[0] + "' created.");
    }

    private void delWarp(Player player, String[] args) {
        if (!player.hasPermission("minecord.warp.set")) {
            Msg.err(player, "You don't have permission.");
            return;
        }
        if (args.length == 0) {
            Msg.err(player, "Usage: /delwarp <name>");
            return;
        }
        WarpStore.Warp warp = store.get(args[0]);
        if (warp == null || !store.delete(warp.name())) {
            Msg.err(player, "No warp called '" + args[0] + "'.");
            return;
        }
        Msg.ok(player, "Deleted warp '" + warp.name() + "'.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player) || args.length != 1) return List.of();
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (!name.equals("warp") && !name.equals("delwarp") && !name.equals("setwarp")) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (WarpStore.Warp w : usable(player)) if (w.name().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(w.name());
        return out;
    }
}
