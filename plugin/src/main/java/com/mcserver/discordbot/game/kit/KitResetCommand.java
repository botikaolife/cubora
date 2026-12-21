package com.mcserver.discordbot.game.kit;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code /kitreset <player> <kit|all>}: forgets a player's claim so they can take the kit again (a one-time kit, or
 * one still on cooldown). {@code all} always means every kit. The player may be offline if they joined this server
 * once. A kit that has since left kits.yml can still be reset by its id, because the claim row is still stored.
 * Belongs to the kits module: it says so and does nothing while that module is off.
 */
public final class KitResetCommand implements CommandExecutor, TabCompleter {

    public static final String ALL = "all";

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final KitService service;
    private final PlayerDirectory directory;

    public KitResetCommand(Plugin plugin, Database db, GameConfig config, KitService service, PlayerDirectory directory) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.service = service;
        this.directory = directory;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!config.kitsEnabled()) {
            Msg.err(sender, "Kits are turned off on this server.");
            return true;
        }
        if (args.length != 2) {
            Msg.info(sender, "Usage: /kitreset <player> <kit|all>");
            return true;
        }
        String kit = args[1].equalsIgnoreCase(ALL) ? null : args[1];
        String by = sender instanceof Player p ? p.getName() : "console";
        Player online = Bukkit.getPlayerExact(args[0]);
        if (online != null) {
            reset(sender, by, online.getUniqueId(), online.getName(), kit);
            return true;
        }
        Tasks.db(plugin, db, () -> directory.find(args[0]), known -> {
            if (known == null) {
                Msg.err(sender, "I don't know a player called " + args[0] + " (they must have joined this server once).");
                return;
            }
            reset(sender, by, known.uuid(), known.name(), kit);
        });
        return true;
    }

    private void reset(CommandSender sender, String by, java.util.UUID uuid, String name, String kit) {
        Tasks.db(plugin, db, () -> service.resetClaims(uuid, kit), count -> {
            if (count == null) {
                Msg.err(sender, "Could not reset the kit - nothing was changed. See the console.");
            } else if (count == 0) {
                Msg.info(sender, name + " has no claim on " + (kit == null ? "any kit" : "'" + kit + "'") + ", so there is nothing to reset.");
            } else {
                String what = kit == null ? count + (count == 1 ? " kit" : " kits") : "kit '" + kit + "'";
                String line = by + " reset " + what + " for " + name;
                Msg.ok(sender, line);
                if (!(sender instanceof org.bukkit.command.ConsoleCommandSender)) plugin.getLogger().info(line);
                Player back = Bukkit.getPlayer(uuid);
                if (back != null && !back.equals(sender)) Msg.info(back, "Staff reset " + what + ": you can claim it again.");
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(p.getName());
            }
        } else if (args.length == 2) {
            if (ALL.startsWith(prefix)) out.add(ALL);
            for (KitManager.Kit k : service.kits().all()) {
                if (k.id().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(k.id());
            }
        }
        return out;
    }
}
