package com.mcserver.discordbot.game.home;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.rank.RankManager;
import com.mcserver.discordbot.game.teleport.TeleportService;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Names;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** /sethome /home /homes /delhome /renamehome. */
public final class HomeCommands implements CommandExecutor, TabCompleter {

    private static final String DEFAULT_NAME = "home";

    private final GameConfig config;
    private final HomeStore homes;
    private final TeleportService teleports;
    private final RankManager ranks;

    public HomeCommands(GameConfig config, HomeStore homes, TeleportService teleports, RankManager ranks) {
        this.config = config;
        this.homes = homes;
        this.teleports = teleports;
        this.ranks = ranks;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have homes.");
            return true;
        }
        if (!config.homesEnabled()) {
            Msg.err(player, "Homes are turned off on this server.");
            return true;
        }
        if (!homes.isLoaded(player.getUniqueId())) {
            Msg.info(player, "Your homes are still loading - try again in a second.");
            return true;
        }
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "sethome" -> setHome(player, args);
            case "home" -> home(player, args);
            case "homes" -> list(player);
            case "delhome" -> delHome(player, args);
            case "renamehome" -> renameHome(player, args);
            default -> { return false; }
        }
        return true;
    }

    /**
     * How many homes this player may have; -1 = unlimited. The base is their rank's {@code homes} (or
     * {@code homes.default-limit}); {@code minecord.homes.<n>} and {@code minecord.homes.unlimited} count when higher.
     */
    public int limitFor(Player player) {
        List<String> held = new ArrayList<>();
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            if (info.getValue()) held.add(info.getPermission());
        }
        return HomeStore.resolveLimit(ranks.homeBase(player, Math.max(0, config.integer("homes.default-limit", 3))),
                player.hasPermission("minecord.homes.unlimited"), held);
    }

    private void setHome(Player player, String[] args) {
        String name = args.length > 0 ? args[0] : DEFAULT_NAME;
        if (!Names.isValid(name)) {
            Msg.err(player, "Home names can use letters, numbers, - and _ (up to 24 characters).");
            return;
        }
        World world = player.getWorld();
        for (String blocked : config.strings("homes.blocked-worlds")) {
            if (blocked.equalsIgnoreCase(world.getName()) && !player.hasPermission("minecord.homes.bypass-worlds")) {
                Msg.err(player, "You can't set homes in this world.");
                return;
            }
        }
        UUID uuid = player.getUniqueId();
        boolean exists = homes.findKey(uuid, name) != null;
        int limit = limitFor(player);
        if (!exists && limit != -1 && homes.count(uuid) >= limit) {
            Msg.err(player, limit == 0
                    ? "You aren't allowed to set homes on this server."
                    : "You've used all " + limit + " of your homes. Remove one with /delhome <name>"
                            + " or move an existing one by using its name.");
            return;
        }
        homes.set(uuid, name, SavedLocation.of(player.getLocation()));
        String used = limit == -1 ? "" : " (" + homes.count(uuid) + "/" + limit + ")";
        Msg.ok(player, exists ? "Moved home '" + name + "' here." + used : "Home '" + name + "' set." + used);
    }

    private void home(Player player, String[] args) {
        UUID uuid = player.getUniqueId();
        List<String> names = homes.names(uuid);
        if (names.isEmpty()) {
            Msg.err(player, "You have no homes yet. Set one with /sethome [name].");
            return;
        }
        String name;
        if (args.length > 0) {
            name = args[0];
        } else if (names.size() == 1) {
            name = names.get(0);
        } else if (homes.findKey(uuid, DEFAULT_NAME) != null) {
            name = DEFAULT_NAME;
        } else {
            list(player);
            return;
        }
        String key = homes.findKey(uuid, name);
        if (key == null) {
            Msg.err(player, "No home called '" + name + "'. Yours: " + String.join(", ", names) + ".");
            return;
        }
        goHome(player, key);
    }

    private void goHome(Player player, String key) {
        SavedLocation saved = homes.get(player.getUniqueId(), key);
        if (saved == null) return;
        teleports.teleport(player, saved.toLocation(), "home", "home '" + key + "'", true, null);
    }

    private void list(Player player) {
        UUID uuid = player.getUniqueId();
        List<String> names = homes.names(uuid);
        if (names.isEmpty()) {
            Msg.err(player, "You have no homes yet. Set one with /sethome [name].");
            return;
        }
        if (config.bool("homes.gui", true)) {
            openGui(player);
            return;
        }
        int limit = limitFor(player);
        Component line = Component.text(Msg.tr(player, "Homes") + " (" + names.size() + (limit == -1 ? "" : "/" + limit) + "): ", NamedTextColor.GRAY);
        for (int i = 0; i < names.size(); i++) {
            String n = names.get(i);
            line = line.append(Component.text(n, NamedTextColor.AQUA).clickEvent(ClickEvent.runCommand("/home " + n)));
            if (i < names.size() - 1) line = line.append(Component.text(", ", NamedTextColor.DARK_GRAY));
        }
        player.sendMessage(line);
    }

    private void openGui(Player player) {
        UUID uuid = player.getUniqueId();
        List<MenuManager.Entry> entries = new ArrayList<>();
        for (String name : homes.names(uuid)) {
            SavedLocation where = homes.get(uuid, name);
            if (where == null) continue;
            Material icon = Material.RED_BED;
            boolean missingWorld = where.toLocation() == null;
            World w = org.bukkit.Bukkit.getWorld(where.world());
            if (w != null && w.getEnvironment() == World.Environment.NETHER) icon = Material.NETHERRACK;
            if (w != null && w.getEnvironment() == World.Environment.THE_END) icon = Material.END_STONE;
            if (missingWorld) icon = Material.BARRIER;
            entries.add(new MenuManager.Entry(Items.make(icon, 1, "§b" + name, List.of(
                    "§7" + where.describe(),
                    missingWorld ? "§cThis world no longer exists" : "§aLeft-click: teleport",
                    "§cShift + right-click: delete")), click -> {
                if (click.isShiftClick() && click.isRightClick()) {
                    homes.delete(uuid, name);
                    Msg.ok(player, "Deleted home '" + name + "'.");
                    if (homes.count(uuid) == 0) player.closeInventory();
                    else openGui(player);
                } else if (click.isLeftClick() && !missingWorld) {
                    player.closeInventory();
                    goHome(player, name);
                }
            }));
        }
        int limit = limitFor(player);
        MenuManager.openPaged(player, "Homes " + (limit == -1 ? "" : "(" + entries.size() + "/" + limit + ")"), entries, 0);
    }

    private void delHome(Player player, String[] args) {
        if (args.length == 0) {
            Msg.err(player, "Usage: /delhome <name>");
            return;
        }
        String key = homes.findKey(player.getUniqueId(), args[0]);
        if (key == null || !homes.delete(player.getUniqueId(), key)) {
            Msg.err(player, "No home called '" + args[0] + "'.");
            return;
        }
        Msg.ok(player, "Deleted home '" + key + "'.");
    }

    private void renameHome(Player player, String[] args) {
        if (args.length < 2) {
            Msg.err(player, "Usage: /renamehome <old> <new>");
            return;
        }
        if (!Names.isValid(args[1])) {
            Msg.err(player, "Home names can use letters, numbers, - and _ (up to 24 characters).");
            return;
        }
        UUID uuid = player.getUniqueId();
        String key = homes.findKey(uuid, args[0]);
        if (key == null) {
            Msg.err(player, "No home called '" + args[0] + "'.");
            return;
        }
        if (!homes.rename(uuid, key, args[1])) {
            Msg.err(player, "You already have a home called '" + args[1] + "'.");
            return;
        }
        Msg.ok(player, "Renamed '" + key + "' to '" + args[1] + "'.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player)) return List.of();
        String name = command.getName().toLowerCase(Locale.ROOT);
        boolean takesName = name.equals("home") || name.equals("delhome") || name.equals("renamehome") || name.equals("sethome");
        if (!takesName || args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String h : homes.names(player.getUniqueId())) if (h.toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(h);
        return out;
    }
}
