package com.mcserver.discordbot.game.progress;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * {@code /achievements} (module {@code achievements}) and {@code /season [claim|top]} (module {@code seasons}).
 * The season track is {@code gameplay.seasons.tiers}; the season name is the {@code seasons.season} setting - changing
 * it starts a new season, and the old one's xp and claims are kept.
 */
public final class ProgressCommands implements CommandExecutor, TabCompleter {

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final Progression progression;

    public ProgressCommands(Plugin plugin, Database db, GameConfig config, SettingsService settings, Progression progression) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.progression = progression;
    }

    private String fmt(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    SeasonTiers.Parsed tiers() {
        SeasonTiers.Parsed parsed = SeasonTiers.parse(config.strings("seasons.tiers"), m -> {
            Material mat = Material.matchMaterial(m);
            return mat != null && mat.isItem() && !mat.isAir();
        });
        for (String e : parsed.errors()) plugin.getLogger().warning("Season tier skipped: " + e);
        return parsed;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("achievements")) achievements(sender);
        else season(sender, args);
        return true;
    }

    private void achievements(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have achievements.");
            return;
        }
        UUID id = player.getUniqueId();
        long percent = settings.getInt("achievements.reward-percent");
        Tasks.db(plugin, db, () -> progression.unlocked(id), have -> {
            if (have == null) {
                Msg.err(sender, "Could not load your achievements.");
                return;
            }
            sender.sendMessage("§8§m      §r §6Achievements §7(" + have.size() + "/" + Achievements.ALL.size() + ") §8§m      ");
            for (Achievements.Achievement a : Achievements.ALL) {
                long reward = Achievements.reward(a, percent);
                sender.sendMessage((have.contains(a.id()) ? "§a✔ §f" : "§8✘ §7") + a.name() + " §8- §7" + a.description()
                        + (reward > 0 ? " §8(" + fmt(reward) + ")" : ""));
            }
        });
    }

    private void season(CommandSender sender, String[] args) {
        String sub = args.length == 0 ? "info" : args[0].toLowerCase(Locale.ROOT);
        String season = progression.season();
        List<SeasonTiers.Tier> tiers = tiers().tiers();
        if (sub.equals("top")) {
            Tasks.db(plugin, db, () -> progression.seasonTop(season, 10), rows -> {
                if (rows == null || rows.isEmpty()) {
                    Msg.info(sender, "Nobody has season XP yet.");
                    return;
                }
                sender.sendMessage("§8§m      §r §bSeason " + season + " §8§m      ");
                int rank = 0;
                for (Progression.SeasonEntry e : rows) sender.sendMessage("§7" + (++rank) + ". §f" + e.name() + " §8- §e" + e.xp() + " XP");
            });
            return;
        }
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have season progress. Try /season top.");
            return;
        }
        UUID id = player.getUniqueId();
        if (sub.equals("claim")) {
            Tasks.db(plugin, db, () -> progression.claimTiers(season, id, tiers), got -> {
                if (got == null) Msg.err(sender, "Could not claim (database error, or your balance is full). Try again later.");
                else if (got.isEmpty()) Msg.info(sender, "Nothing to claim yet. Earn season XP from quests, jobs and daily rewards.");
                else {
                    for (String g : got) Msg.ok(sender, "Claimed " + g);
                    Msg.info(sender, "Items are in /collect; keys are used with /crate.");
                }
            });
            return;
        }
        Tasks.db(plugin, db, () -> new Object[]{progression.seasonXpOf(season, id), progression.claimedTiers(season, id)}, r -> {
            if (r == null) {
                Msg.err(sender, "Could not load the season.");
                return;
            }
            long xp = (Long) r[0];
            @SuppressWarnings("unchecked") Set<Integer> claimed = (Set<Integer>) r[1];
            sender.sendMessage("§8§m      §r §bSeason " + season + " §7- " + xp + " XP §8§m      ");
            for (SeasonTiers.Tier t : tiers) {
                String mark = claimed.contains(t.number()) ? "§a✔" : xp >= t.xp() ? "§e!" : "§8•";
                sender.sendMessage(mark + " §7Tier " + t.number() + " §8(" + t.xp() + " XP) §f" + t.reward().describe(config.currencySymbol()));
            }
            Msg.info(sender, "/season claim takes every reward you have reached.");
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equalsIgnoreCase("season") || args.length != 1) return List.of();
        String p = args[0].toLowerCase(Locale.ROOT);
        return List.of("claim", "top").stream().filter(s -> s.startsWith(p)).toList();
    }
}
