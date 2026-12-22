package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.ops.OpsAlerts.Kind;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The {@code health} module: measures the server every ten seconds, keeps a point every few minutes and totals per day,
 * and tells staff when something is wrong for a while. A second thread notices when the server itself hangs.
 */
public final class HealthModule implements Listener, CommandExecutor, TabCompleter {

    public static final String PERMISSION = "minecord.health";
    private static final String ALIVE = "health.alive";
    private static final long MB = 1024 * 1024;
    private static final long GB = 1024 * MB;
    private static final int MEASURE_SECONDS = 10;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH);

    /** What the server is doing right now. */
    public record Now(double[] tps, double mspt, long usedMb, long maxMb, long freeGb, long upSeconds, int players, int maxPlayers, List<String> worlds) { }

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final OpsStore store;
    private final OpsAlerts alerts;
    private final AtomicInteger messages = new AtomicInteger();
    private Watch lag;
    private Watch memory;
    private Watch disk;
    private Watch punished;
    private BukkitTask timer;
    private ScheduledExecutorService hangWatch;
    private long seconds;
    private volatile long lastTick;
    private volatile int online;
    // since the last point
    private double worstTps;
    private double msptSum;
    private int measured;
    private long leastUsed;
    private int most;
    // today; null until it was read
    private OpsStore.Day today;
    private int newPlayers;
    private int newFresh;

    HealthModule(Plugin plugin, Database db, SettingsService settings, OpsStore store, OpsAlerts alerts) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.alerts = alerts;
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    public void start() {
        long now = now();
        String alive = store.value(ALIVE);
        store.value(ALIVE, String.valueOf(now));
        lag = new Watch();
        memory = new Watch();
        disk = new Watch();
        punished = new Watch();
        seconds = 0;
        lastTick = 0;
        today = null;
        newPlayers = 0;
        newFresh = 0;
        messages.set(0);
        clearPoint();
        String day = LocalDate.now().toString();
        int here = Bukkit.getOnlinePlayers().size();
        Tasks.db(plugin, db, () -> store.days(1), days -> {
            if (timer == null) return;
            today = days != null && !days.isEmpty() && days.get(0).day().equals(day) ? days.get(0) : new OpsStore.Day(day, here, 0, here, 0, 0);
        });
        boolean starting = Bukkit.getCurrentTick() < 20 && here == 0;
        timer = Bukkit.getScheduler().runTaskTimer(plugin, this::second, 20, 20);
        hangWatch = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "Minecord-Hang-Watch");
            t.setDaemon(true);
            return t;
        });
        hangWatch.scheduleWithFixedDelay(new HangCheck(), 5, 1, TimeUnit.SECONDS);
        // The first tick comes when the server is done starting, and Discord alerts are connected to it.
        if (starting && alive.matches("\\d+")) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (timer != null && on("health.alert-crash")) alerts.raise(Kind.CRASH, "crash", "The server did not stop properly. It was last seen running "
                        + Durations.format(now - Long.parseLong(alive)) + " before this start.");
            });
        }
    }

    public void stop() {
        if (timer != null) timer.cancel();
        timer = null;
        if (hangWatch != null) hangWatch.shutdownNow();
        hangWatch = null;
        OpsStore.Day day = takeDay();
        db.async(() -> {
            if (day != null) store.day(day);
            store.value(ALIVE, ""); // a proper end; without it the next start knows about a crash
        });
    }

    private boolean on(String key) {
        return settings.getBoolean("health.alerts") && settings.getBoolean(key);
    }

    private long limit(String key) {
        return settings.getBoolean("health.alerts") ? settings.getInt(key) : 0;
    }

    // ---- measuring

    /** Runs on its own thread, because a server that hangs can't say so itself. */
    private final class HangCheck implements Runnable {
        private long since;

        @Override
        public void run() {
            try {
                long last = lastTick;
                long max = limit("health.alert-freeze-seconds");
                // An empty server may stop ticking on purpose, so it is only watched with players on.
                boolean hangs = max > 0 && last > 0 && online > 0 && System.currentTimeMillis() - last > max * 1000;
                if (hangs && since == 0) {
                    since = last;
                    alerts.raise(Kind.FREEZE, "freeze", "The server has not answered for " + max + " seconds with " + online + " players on.");
                } else if (!hangs && since > 0) {
                    alerts.better(Kind.FREEZE, "The server answers again, after about " + (last - since) / 1000 + " seconds.");
                    since = 0;
                }
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Watching for hangs failed: " + e.getMessage());
            }
        }
    }

    private void second() {
        lastTick = System.currentTimeMillis();
        online = Bukkit.getOnlinePlayers().size();
        most = Math.max(most, online);
        seconds++;
        long now = now();
        if (seconds % MEASURE_SECONDS == 0) measure(now);
        if (seconds % 60 == 0) minute(now);
        if (seconds % (settings.getInt("health.snapshot-minutes") * 60) == 0) point(now);
    }

    private void clearPoint() {
        worstTps = 20;
        msptSum = 0;
        measured = 0;
        leastUsed = Long.MAX_VALUE;
        most = 0;
    }

    private static long used() {
        return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
    }

    private void measure(long now) {
        double tps = Math.min(20, Bukkit.getTPS()[0]);
        worstTps = Math.min(worstTps, tps);
        msptSum += Bukkit.getAverageTickTime();
        measured++;
        long used = used();
        leastUsed = Math.min(leastUsed, used); // it always grows until Java cleans up, so the lowest value is the honest one
        long hold = settings.getInt("health.alert-minutes") * 60;
        long quiet = settings.getInt("health.cooldown-minutes") * 60;
        long minTps = limit("health.alert-tps");
        switch (lag.see(minTps > 0 && tps < minTps, now, hold, quiet)) {
            case RAISED -> alerts.raise(Kind.LAG, "lag", "The server is slow: " + Trend.number(tps) + " TPS, " + Trend.number(Bukkit.getAverageTickTime()) + " ms per tick, " + online + " players.");
            case RECOVERED -> alerts.better(Kind.LAG, "The server is fast again: " + Trend.number(tps) + " TPS.");
            default -> { }
        }
        long maxPercent = limit("health.alert-memory-percent");
        long percent = used * 100 / Runtime.getRuntime().maxMemory();
        switch (memory.see(maxPercent > 0 && percent > maxPercent, now, hold, quiet)) {
            case RAISED -> alerts.raise(Kind.MEMORY, "memory", "Memory is nearly full: " + percent + "% of " + Runtime.getRuntime().maxMemory() / MB + " MB.");
            case RECOVERED -> alerts.better(Kind.MEMORY, "There is enough free memory again: " + percent + "% used.");
            default -> { }
        }
    }

    private void minute(long now) {
        if (today != null) {
            String date = LocalDate.now().toString();
            OpsStore.Day d = takeDay();
            d = new OpsStore.Day(d.day(), d.players(), d.fresh(), Math.max(d.peak(), online), d.messages(), d.minutes() + 1);
            if (date.equals(d.day())) today = d;
            else {
                today = new OpsStore.Day(date, online, 0, online, 0, 0);
                dayOver(d, now);
            }
        }
        long minFree = limit("health.alert-disk-gb");
        long most = limit("health.alert-punishments");
        long quiet = settings.getInt("health.cooldown-minutes") * 60;
        boolean count = seconds % 300 == 0;
        Tasks.db(plugin, db, () -> {
            store.value(ALIVE, String.valueOf(now));
            return new long[]{plugin.getDataFolder().getUsableSpace(), most > 0 && count ? store.punishments(now - 3600) : -1};
        }, v -> {
            if (v == null || timer == null) return;
            // 0 means the system does not say how much is free.
            if (disk.see(minFree > 0 && v[0] > 0 && v[0] < minFree * GB, now, 0, quiet) == Watch.Change.RAISED) {
                alerts.raise(Kind.DISK, "disk", "The disk is nearly full: " + v[0] / MB + " MB free. A full disk damages worlds.");
            }
            if (v[1] >= 0 && punished.see(most > 0 && v[1] >= most, now, 0, quiet) == Watch.Change.RAISED) {
                alerts.raise(Kind.MODERATION, "punishments", v[1] + " punishments in the last hour. /audit and /security actions show who did what.");
            }
        });
    }

    /** Adds what happened since the last minute to the day. Main thread. */
    private OpsStore.Day takeDay() {
        OpsStore.Day d = today;
        if (d == null) return null;
        int said = messages.getAndSet(0);
        today = new OpsStore.Day(d.day(), d.players() + newPlayers, d.fresh() + newFresh, Math.max(d.peak(), online), d.messages() + said, d.minutes());
        newPlayers = 0;
        newFresh = 0;
        return today;
    }

    private void dayOver(OpsStore.Day d, long now) {
        long percent = limit("health.alert-activity-percent");
        long keep = settings.getInt("health.keep-days") * 86_400;
        db.async(() -> {
            store.day(d);
            String odd = Trend.unusual(d, store.days(9).stream().filter(x -> x.day().compareTo(d.day()) < 0).toList(), percent);
            if (odd != null) alerts.raise(Kind.ACTIVITY, d.day(), odd);
            store.prune(now - keep, LocalDate.now().minusDays(365).toString(), now - 90 * 86_400L);
        });
    }

    private void point(long now) {
        if (measured == 0) return;
        OpsStore.Point p = new OpsStore.Point(now, worstTps, msptSum / measured, (int) (leastUsed * 100 / Runtime.getRuntime().maxMemory()), most);
        OpsStore.Day d = today;
        clearPoint();
        db.async(() -> {
            store.point(p);
            if (d != null) store.day(d);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        long midnight = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        if (!p.hasPlayedBefore()) newFresh++;
        // Who was here earlier today was counted then.
        if (p.getLastPlayed() < midnight) newPlayers++;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        if (settings.getBoolean("health.count-messages")) messages.incrementAndGet();
    }

    // ---- reading

    /** Main thread. */
    public Now read() {
        List<String> worlds = new ArrayList<>();
        for (World w : Bukkit.getWorlds()) worlds.add(w.getName() + ": " + w.getChunkCount() + " chunks, " + w.getEntityCount() + " entities, " + w.getPlayers().size() + " players");
        File data = plugin.getDataFolder();
        return new Now(Bukkit.getTPS(), Bukkit.getAverageTickTime(), used() / MB, Runtime.getRuntime().maxMemory() / MB, data.getUsableSpace() / GB,
                ManagementFactory.getRuntimeMXBean().getUptime() / 1000, Bukkit.getOnlinePlayers().size(), Bukkit.getMaxPlayers(), worlds);
    }

    public OpsStore store() {
        return store;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        switch (args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT)) {
            case "" -> current(sender);
            case "trend" -> trend(sender, args.length > 1 ? args[1] : "24h");
            case "days" -> days(sender);
            case "alerts" -> Tasks.db(plugin, db, () -> store.recent(10), list -> {
                if (list == null || list.isEmpty()) Msg.info(sender, "There were no alerts.");
                else for (OpsStore.Signal s : list) Msg.raw(sender, "§7" + Durations.format(now() - s.at()) + " ago §c" + Kind.label(s.kind()) + " §f" + s.text());
            });
            default -> Msg.info(sender, "/health | trend [6h|24h|7d] | days | alerts. What sets off an alert is in /settings, under Server health.");
        }
        return true;
    }

    private void current(CommandSender to) {
        Now n = read();
        String colour = n.tps()[0] >= 18 ? "§a" : n.tps()[0] >= 15 ? "§e" : "§c";
        Msg.info(to, "TPS " + colour + Trend.number(Math.min(20, n.tps()[0])) + " §7(1 min), " + Trend.number(Math.min(20, n.tps()[1])) + " (5 min), " + Trend.number(Math.min(20, n.tps()[2]))
                + " (15 min). A tick takes §f" + Trend.number(n.mspt()) + " ms§7 of 50.");
        Msg.info(to, "Memory §f" + n.usedMb() + "§7 of " + n.maxMb() + " MB, disk §f" + n.freeGb() + " GB§7 free, up §f" + Durations.format(n.upSeconds()) + "§7, §f" + n.players() + "§7 of " + n.maxPlayers() + " players.");
        for (String w : n.worlds()) Msg.raw(to, "§8- §7" + w);
        Msg.info(to, "Over time: /health trend, /health days, /health alerts.");
    }

    private void trend(CommandSender to, String span) {
        long length = Durations.parseSeconds(span).orElse(0);
        if (length < 3600 || length > 365 * 86_400L) {
            Msg.err(to, "Say how far back: 6h, 24h or 7d.");
            return;
        }
        long now = now();
        Tasks.db(plugin, db, () -> store.points(now - length), points -> {
            if (points == null || points.isEmpty()) {
                Msg.info(to, "Nothing was recorded in that time yet. A point is added every " + settings.getInt("health.snapshot-minutes") + " minutes.");
                return;
            }
            Msg.info(to, "The last " + Durations.format(length) + ": average TPS, slowest TPS, most memory, most players.");
            for (Trend.Slot s : Trend.slots(points, now - length, now, 12)) {
                String time = TIME.format(Instant.ofEpochSecond(s.from()).atZone(ZoneId.systemDefault()));
                Msg.raw(to, s.points() == 0 ? "§8" + time + " not running" : "§7" + time + " " + (s.lowestTps() >= 18 ? "§a" : s.lowestTps() >= 15 ? "§e" : "§c") + Trend.bar(s.tps(), 20)
                        + " §f" + Trend.number(s.tps()) + "§7, " + Trend.number(s.lowestTps()) + ", " + s.memory() + "%, " + s.players());
            }
        });
    }

    private void days(CommandSender to) {
        OpsStore.Day live = takeDay();
        Tasks.db(plugin, db, () -> store.days(14), days -> {
            List<OpsStore.Day> all = new ArrayList<>(days == null ? List.of() : days);
            if (live != null) {
                all.removeIf(d -> d.day().equals(live.day()));
                all.add(0, live);
            }
            if (all.isEmpty()) Msg.info(to, "Nothing was recorded yet.");
            boolean said = settings.getBoolean("health.count-messages");
            for (OpsStore.Day d : all) {
                Msg.raw(to, "§7" + d.day() + " §f" + d.players() + "§7 players, §f" + d.fresh() + "§7 new, at most §f" + d.peak() + "§7 at once" + (said ? ", §f" + d.messages() + "§7 messages" : "")
                        + ", ran " + Durations.format(d.minutes() * 60L));
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERMISSION)) return List.of();
        if (args.length == 1) return Lookup.matching(List.of("trend", "days", "alerts"), args);
        return args.length == 2 && args[0].equalsIgnoreCase("trend") ? Lookup.matching(List.of("6h", "24h", "7d"), args) : List.of();
    }
}
