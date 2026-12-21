package com.mcserver.discordbot.game.stats;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.home.HomeStore;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Money;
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
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

/** /profile /stats /playtime /seen. */
public final class StatsCommands implements CommandExecutor, TabCompleter {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private record Loaded(UUID uuid, String name, boolean online, StatsStore.PlayerStats stats, Long balance, int homes) { }

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final StatsStore store;
    private final StatsTracker tracker;
    private final PlayerDirectory directory;
    private final EconomyStore economy;
    private final HomeStore homes;

    public StatsCommands(Plugin plugin, Database db, GameConfig config, StatsStore store, StatsTracker tracker,
                         PlayerDirectory directory, EconomyStore economy, HomeStore homes) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.store = store;
        this.tracker = tracker;
        this.directory = directory;
        this.economy = economy;
        this.homes = homes;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!config.statsEnabled()) {
            Msg.err(sender, "Statistics are turned off on this server.");
            return true;
        }
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("playtime") && args.length > 0 && args[0].equalsIgnoreCase("top")) {
            top(sender);
            return true;
        }
        String target = args.length > 0 ? args[0] : null;
        if (target == null && !(sender instanceof Player)) {
            Msg.err(sender, "Usage: /" + name + " <player>");
            return true;
        }
        if (target != null && sender instanceof Player self && !self.getName().equalsIgnoreCase(target)
                && !name.equals("seen") && !sender.hasPermission("minecord.profile.others")) {
            Msg.err(sender, "You can only look at your own " + name + ".");
            return true;
        }
        if (name.equals("seen") && target == null) {
            Msg.err(sender, "Usage: /seen <player>");
            return true;
        }
        lookup(sender, target, loaded -> {
            switch (name) {
                case "profile" -> profile(sender, loaded);
                case "stats" -> stats(sender, loaded);
                case "playtime" -> playtime(sender, loaded);
                case "seen" -> seen(sender, loaded);
                default -> { }
            }
        });
        return true;
    }

    /** Resolves the player (self when {@code name} is null), flushes live counters, then reads everything on the database thread. */
    private void lookup(CommandSender sender, String name, Consumer<Loaded> then) {
        Player online = name == null ? (Player) sender : Bukkit.getPlayerExact(name);
        UUID knownUuid = online != null ? online.getUniqueId() : null;
        String knownName = online != null ? online.getName() : null;
        if (knownUuid != null) tracker.flush(knownUuid); // queued before the read below, so numbers are current

        Tasks.db(plugin, db, () -> {
            UUID uuid = knownUuid;
            String display = knownName;
            if (uuid == null) {
                PlayerDirectory.Known known = directory.find(name);
                if (known == null) return null;
                uuid = known.uuid();
                display = known.name();
            }
            StatsStore.PlayerStats stats = store.find(uuid);
            Long balance = config.economyEnabled() ? economy.find(uuid) : null;
            return new Loaded(uuid, display, knownUuid != null, stats, balance, 0);
        }, loaded -> {
            if (loaded == null) {
                Msg.err(sender, "I don't know a player called " + name + " (they must have joined this server once).");
                return;
            }
            then.accept(new Loaded(loaded.uuid(), loaded.name(), Bukkit.getPlayer(loaded.uuid()) != null, loaded.stats(),
                    loaded.balance(), homes.count(loaded.uuid())));
        });
    }

    private void profile(CommandSender sender, Loaded p) {
        StatsStore.PlayerStats s = p.stats();
        sender.sendMessage("§8§m      §r §b" + p.name() + "'s profile §8§m      ");
        sender.sendMessage("§7Status: " + (p.online() ? "§aonline" : "§coffline"
                + (s != null ? " §7(last seen " + Durations.format(Instant.now().getEpochSecond() - s.lastSeen()) + " ago)" : "")));
        if (s == null) {
            sender.sendMessage("§7No statistics recorded yet.");
        } else {
            sender.sendMessage("§7First joined: §f" + DATE.format(Instant.ofEpochSecond(s.firstJoin())) + " §8| §7Logins: §f" + s.joins());
            sender.sendMessage("§7Playtime: §f" + Durations.format(s.playtimeSeconds()));
            sender.sendMessage("§7Kills: §f" + s.kills() + " §8| §7Deaths: §f" + s.deaths() + " §8| §7K/D: §f" + s.kdRatio());
        }
        if (p.balance() != null) sender.sendMessage("§7Balance: §a" + Money.format(p.balance(), config.currencySymbol()));
        if (p.homes() > 0) sender.sendMessage("§7Homes: §f" + p.homes());
    }

    private void stats(CommandSender sender, Loaded p) {
        StatsStore.PlayerStats s = p.stats();
        if (s == null) {
            Msg.info(sender, p.name() + " has no recorded statistics yet.");
            return;
        }
        sender.sendMessage("§8§m      §r §b" + p.name() + "'s statistics §8§m      ");
        sender.sendMessage("§7Player kills: §f" + s.kills() + " §8| §7Mob kills: §f" + s.mobKills() + " §8| §7Deaths: §f" + s.deaths()
                + " §8| §7K/D: §f" + s.kdRatio());
        sender.sendMessage("§7Blocks broken: §f" + String.format(Locale.ROOT, "%,d", s.blocksBroken())
                + " §8| §7Blocks placed: §f" + String.format(Locale.ROOT, "%,d", s.blocksPlaced()));
        sender.sendMessage("§7Playtime: §f" + Durations.format(s.playtimeSeconds()) + " §8| §7Logins: §f" + s.joins());
    }

    private void playtime(CommandSender sender, Loaded p) {
        long seconds = p.stats() == null ? 0 : p.stats().playtimeSeconds();
        Msg.info(sender, p.name() + " has played for §f" + Durations.format(seconds) + "§7.");
    }

    private void seen(CommandSender sender, Loaded p) {
        if (p.online()) {
            Msg.info(sender, p.name() + " is §aonline §7right now.");
            return;
        }
        if (p.stats() == null) {
            Msg.info(sender, p.name() + " has joined before, but I have no record of when they were last on.");
            return;
        }
        long ago = Instant.now().getEpochSecond() - p.stats().lastSeen();
        Msg.info(sender, p.name() + " was last seen §f" + Durations.format(ago) + " ago §7(" + STAMP.format(Instant.ofEpochSecond(p.stats().lastSeen())) + ").");
    }

    private void top(CommandSender sender) {
        for (Player p : Bukkit.getOnlinePlayers()) tracker.flush(p.getUniqueId());
        Tasks.db(plugin, db, () -> store.topPlaytime(10), list -> {
            if (list == null || list.isEmpty()) {
                Msg.info(sender, "Nobody has any playtime yet.");
                return;
            }
            sender.sendMessage("§8§m      §r §bMost playtime §8§m      ");
            int rank = 0;
            for (StatsStore.PlayerStats s : list) {
                rank++;
                sender.sendMessage("§7" + rank + ". §f" + s.name() + " §8- §a" + Durations.format(s.playtimeSeconds()));
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if (command.getName().equalsIgnoreCase("playtime")) out.add("top");
        for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(prefix));
        return out;
    }
}
