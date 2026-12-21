package com.mcserver.discordbot.game.log;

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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * {@code /activity <player>} shows a player's newest activity rows and how many more there are; {@code /activity}
 * alone shows the usage and what is being logged. The player may be offline: they are found among the players
 * online, then in the last-known-name table. The text is {@link LogView}; the permission is checked by Bukkit
 * through plugin.yml ({@value #PERMISSION}).
 */
public final class ActivityCommand implements CommandExecutor, TabCompleter {

    public static final String PERMISSION = "minecord.activity";

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final LogService log;
    private final PlayerDirectory directory;

    public ActivityCommand(Plugin plugin, Database db, GameConfig config, LogService log, PlayerDirectory directory) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.log = log;
        this.directory = directory;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!config.activityEnabled()) {
            Msg.err(sender, "The activity log is turned off on this server.");
            return true;
        }
        if (args.length != 1) {
            Msg.info(sender, "Usage: /activity <player>");
            LogService.Settings settings = log.settings();
            Msg.info(sender, LogView.kindsLine(settings.kinds(), settings.retentionDays()));
            return true;
        }
        resolve(sender, args[0], (uuid, name) ->
                Tasks.db(plugin, db, () -> log.history(uuid), history -> {
                    if (history == null) {
                        Msg.err(sender, "Could not read the activity log. See the console.");
                        return;
                    }
                    long now = Instant.now().getEpochSecond();
                    for (String line : LogView.history(name, history.newest(), history.total(), now)) Msg.info(sender, line);
                }));
        return true;
    }

    /** Online players first, then the last-known-name table (a blocking read, so off the main thread). */
    private void resolve(CommandSender sender, String name, BiConsumer<UUID, String> then) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            then.accept(online.getUniqueId(), online.getName());
            return;
        }
        Tasks.db(plugin, db, () -> directory.find(name), known -> {
            if (known == null) {
                Msg.err(sender, "I don't know a player called " + name + " (they must have joined this server once).");
                return;
            }
            then.accept(known.uuid(), known.name());
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(p.getName());
        }
        return out;
    }
}
