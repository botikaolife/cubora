package com.mcserver.discordbot.game.announce;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.List;
import java.util.Locale;

/**
 * {@code /announcements [status|list|now]}: how many announcements are set and how often they go out, the list of
 * messages as written in config.yml, and sending the next one right away. The text is {@link AnnounceView}; the
 * permission is checked by Bukkit through plugin.yml ({@value #PERMISSION}).
 */
public final class AnnounceCommand implements CommandExecutor, TabCompleter {

    public static final String PERMISSION = "minecord.announcements";
    static final int LIST_LIMIT = 20;
    static final int PROBLEM_LIMIT = 5;
    private static final List<String> SUBCOMMANDS = List.of("status", "list", "now");

    private final GameConfig config;
    private final AnnounceService service;
    private final AnnounceRuntime runtime;

    public AnnounceCommand(GameConfig config, AnnounceService service, AnnounceRuntime runtime) {
        this.config = config;
        this.service = service;
        this.runtime = runtime;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!config.announcementsEnabled()) {
            Msg.err(sender, "Announcements are turned off on this server.");
            return true;
        }
        String sub = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        if (args.length > 1 || !SUBCOMMANDS.contains(sub)) {
            Msg.info(sender, "Usage: /announcements [status|list|now]");
            return true;
        }
        AnnounceService.Settings s = service.settings();
        switch (sub) {
            case "status" -> {
                Msg.info(sender, AnnounceView.status(s.messages().size(), s.intervalSeconds(), s.mode()));
                List<String> lines = AnnounceView.problemLines(service.problems());
                for (int i = 0; i < Math.min(PROBLEM_LIMIT, lines.size()); i++) Msg.err(sender, lines.get(i));
                if (lines.size() > PROBLEM_LIMIT) Msg.err(sender, AnnounceView.moreProblems(lines.size() - PROBLEM_LIMIT));
            }
            case "list" -> {
                if (s.messages().isEmpty()) {
                    Msg.info(sender, AnnounceView.status(0, s.intervalSeconds(), s.mode()));
                    break;
                }
                int shown = Math.min(LIST_LIMIT, s.messages().size());
                for (int i = 0; i < shown; i++) Msg.info(sender, AnnounceView.line(i + 1, s.messages().get(i)));
                if (s.messages().size() > shown) Msg.info(sender, AnnounceView.moreMessages(s.messages().size() - shown));
            }
            default -> {
                if (runtime.sendNext()) Msg.ok(sender, "Sent the next announcement.");
                else Msg.err(sender, "Nothing was sent: no announcement is set, or nobody online may see one.");
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return SUBCOMMANDS.stream().filter(w -> w.startsWith(prefix)).toList();
    }
}
