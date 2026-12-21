package com.mcserver.discordbot.game.kit;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /kit [name] and /kits. */
public final class KitCommands implements CommandExecutor, TabCompleter {

    private final GameConfig config;
    private final KitService service;

    public KitCommands(GameConfig config, KitService service) {
        this.config = config;
        this.service = service;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can claim kits.");
            return true;
        }
        if (!config.kitsEnabled()) {
            Msg.err(player, "Kits are turned off on this server.");
            return true;
        }
        if (args.length == 0 || command.getName().equalsIgnoreCase("kits")) {
            service.openMenu(player);
            return true;
        }
        KitManager.Kit kit = service.kits().get(args[0]);
        if (kit == null || !service.mayUse(player, kit)) {
            Msg.err(player, "No kit called '" + args[0] + "'. Use /kits to see yours.");
            return true;
        }
        service.claim(player, kit);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player) || args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (KitManager.Kit k : service.kits().all()) {
            if (service.mayUse(player, k) && service.rankAllows(player, k) && k.id().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(k.id());
        }
        return out;
    }
}
