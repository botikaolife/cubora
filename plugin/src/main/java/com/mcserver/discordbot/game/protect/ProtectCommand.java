package com.mcserver.discordbot.game.protect;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.List;
import java.util.Locale;

/**
 * {@code /protection [status]}: what spawn protection stops, and any problems found in config.yml. The permission
 * ({@value #PERMISSION}) is checked by Bukkit through plugin.yml.
 */
public final class ProtectCommand implements CommandExecutor, TabCompleter {

    public static final String PERMISSION = "minecord.protection";
    static final int PROBLEM_LIMIT = 5;

    private final GameConfig config;
    private final ProtectService service;

    public ProtectCommand(GameConfig config, ProtectService service) {
        this.config = config;
        this.service = service;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!config.protectionEnabled()) {
            Msg.err(sender, "Spawn protection is turned off on this server.");
            return true;
        }
        if (args.length > 1 || (args.length == 1 && !args[0].equalsIgnoreCase("status"))) {
            Msg.info(sender, "Usage: /protection [status]");
            return true;
        }
        Msg.info(sender, ProtectView.status(service.settings()));
        for (String line : ProtectView.problemLines(service.problems(), PROBLEM_LIMIT)) Msg.err(sender, line);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        return "status".startsWith(args[0].toLowerCase(Locale.ROOT)) ? List.of("status") : List.of();
    }
}
