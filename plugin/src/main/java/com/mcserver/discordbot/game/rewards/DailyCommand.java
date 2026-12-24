package com.mcserver.discordbot.game.rewards;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code rewards} module: {@code /daily} pays a daily reward that grows with a streak of consecutive days, and
 * {@code /daily top} lists the longest live streaks. Days are UTC. The listener (an optional join reminder) is the module.
 */
public final class DailyCommand implements CommandExecutor, TabCompleter, Listener {

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final DailyStore store;
    private final com.mcserver.discordbot.game.progress.Progression progression;
    /** Players with a claim on its way to the database: a second /daily in that moment is refused, not queued. */
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();

    public DailyCommand(Plugin plugin, Database db, GameConfig config, SettingsService settings, DailyStore store,
                        com.mcserver.discordbot.game.progress.Progression progression) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
        this.progression = progression;
    }

    static long today() {
        return LocalDate.now(ZoneOffset.UTC).toEpochDay();
    }

    private String fmt(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    private long cents(String key) {
        return Math.max(0, settings.getInt(key)) * 100;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("top")) {
            top(sender);
            return true;
        }
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can claim a daily reward. Try /daily top.");
            return true;
        }
        UUID id = player.getUniqueId();
        if (!pending.add(id)) return true;
        long today = today();
        long base = cents("rewards.daily-amount");
        long bonus = cents("rewards.streak-bonus");
        long cap = settings.getInt("rewards.streak-cap-days");
        long now = Instant.now().getEpochSecond();
        long seasonXp = settings.getInt("rewards.season-xp");
        Tasks.db(plugin, db, () -> {
            DailyStore.Claim c = store.claim(id, today, base, bonus, cap, now);
            if (c.status() == DailyStore.Status.OK) {
                progression.add(id, com.mcserver.discordbot.game.progress.Counters.DAILY_CLAIMS, 1);
                progression.best(id, com.mcserver.discordbot.game.progress.Counters.DAILY_STREAK, c.streak());
                progression.seasonXp(id, seasonXp);
            }
            return c;
        }, claim -> {
            pending.remove(id);
            if (claim == null) {
                Msg.err(sender, "Could not claim right now (database error). Nothing was given; try again.");
                return;
            }
            switch (claim.status()) {
                case OK -> {
                    Msg.ok(sender, "Daily reward: §a" + fmt(claim.amount()) + "§7. Streak: §e" + claim.streak()
                            + (claim.streak() == 1 ? " day" : " days") + "§7.");
                    long next = DailyRules.payout(base, bonus, claim.streak() + 1, cap);
                    Msg.info(sender, "Come back tomorrow (UTC) for " + fmt(next) + ".");
                }
                case ALREADY_CLAIMED -> Msg.err(sender, "You already claimed today's reward. Streak: " + claim.streak()
                        + ". The next one opens at midnight UTC.");
                case RECEIVER_FULL -> Msg.err(sender, "Your balance is full, so nothing was claimed.");
            }
        });
        return true;
    }

    private void top(CommandSender sender) {
        long today = today();
        Tasks.db(plugin, db, () -> store.topStreaks(today, 10), rows -> {
            if (rows == null) {
                Msg.err(sender, "Could not load the streaks.");
                return;
            }
            if (rows.isEmpty()) {
                Msg.info(sender, "Nobody has a daily streak yet. Start one with /daily.");
                return;
            }
            Msg.raw(sender, "§8§m      §r §bLongest daily streaks §8§m      ");
            int rank = 0;
            for (DailyStore.TopEntry e : rows) Msg.raw(sender, "§7" + (++rank) + ". §f" + e.name() + " §8- §e" + e.streak() + " days");
        });
    }

    private java.util.function.Predicate<Player> worksHere = p -> true;
    /** Who came online and was not told yet, because rewards are off where they are. */
    private final Set<UUID> untold = new java.util.HashSet<>();

    /** @param worksHere rewards are on where the player is */
    public void places(java.util.function.Predicate<Player> worksHere) {
        this.worksHere = worksHere;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        untold.add(event.getPlayer().getUniqueId());
        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> remind(event.getPlayer()), 20L); // after the way to the lobby
    }

    @EventHandler
    public void onWorld(org.bukkit.event.player.PlayerChangedWorldEvent event) {
        remind(event.getPlayer());
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        untold.remove(event.getPlayer().getUniqueId());
    }

    private void remind(Player player) {
        if (!player.isOnline() || !worksHere.test(player) || !untold.remove(player.getUniqueId())) return;
        if (!settings.getBoolean("rewards.join-reminder")) return;
        UUID id = player.getUniqueId();
        long today = today();
        Tasks.db(plugin, db, () -> store.last(id), last -> {
            if (last == null || last.day() == today || !player.isOnline()) return;
            long streak = DailyRules.currentStreak(last.day(), last.streak(), today);
            Msg.info(player, "Your daily reward is ready: /daily" + (streak > 0 ? " (keep your " + streak + "-day streak)" : "") + ".");
        });
    }

    /** Module stop: forget claims in flight; their database work still finishes and pays. */
    public void clear() {
        pending.clear();
        untold.clear();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 && "top".startsWith(args[0].toLowerCase(Locale.ROOT)) ? List.of("top") : List.of();
    }
}
