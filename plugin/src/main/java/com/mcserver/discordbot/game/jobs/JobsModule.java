package com.mcserver.discordbot.game.jobs;

import com.mcserver.discordbot.OldName;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.progress.Counters;
import com.mcserver.discordbot.game.progress.Progression;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code jobs} module: {@code /jobs} to list, join, leave, see your levels and the top workers of a job. Working a
 * job (breaking, killing, fishing what it lists in {@code gameplay.jobs.pay}) earns money and xp; levels raise the pay.
 * Earnings are added up in memory and paid every 10 seconds as one ledger line, so a busy miner does not write to the
 * database for every block. Blocks players placed, mobs from spawners, creative mode and the hourly cap stop farming.
 */
public final class JobsModule implements CommandExecutor, TabCompleter, Listener {

    private static final int PLACED_MEMORY = 200_000;

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final JobStore store;
    private final EconomyStore economy;
    private final Progression progression;
    private final NamespacedKey spawnerKey;

    private final Map<UUID, Map<String, Long>> joined = new ConcurrentHashMap<>();
    private final Map<UUID, Long> pendingCents = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Long>> pendingXp = new ConcurrentHashMap<>();
    private final Map<UUID, long[]> hourly = new ConcurrentHashMap<>(); // {hour, cents earned in it}
    private final Map<String, Boolean> placed = new LinkedHashMap<>(16, 0.75f, false) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) { return size() > PLACED_MEMORY; }
    };
    private volatile JobCatalog.Parsed catalog = new JobCatalog.Parsed(Map.of(), List.of());
    private BukkitTask flusher;

    public JobsModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, JobStore store,
                      EconomyStore economy, Progression progression) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
        this.economy = economy;
        this.progression = progression;
        this.spawnerKey = new NamespacedKey(plugin, "spawner_mob");
    }

    public void start() {
        stop();
        reload();
        for (Player p : Bukkit.getOnlinePlayers()) load(p.getUniqueId());
        flusher = Bukkit.getScheduler().runTaskTimer(plugin, () -> db.async(this::flush), 200L, 200L);
    }

    public void stop() {
        if (flusher != null) flusher.cancel();
        flusher = null;
        db.async(this::flush); // pay what was earned before the switch
    }

    public void reload() {
        catalog = JobCatalog.parse(config.strings("jobs.pay"));
        for (String e : catalog.errors()) plugin.getLogger().warning("Job pay line skipped: " + e);
    }

    private void load(UUID uuid) {
        db.async(() -> {
            Map<String, Long> jobs = store.jobs(uuid);
            if (Bukkit.getPlayer(uuid) != null) joined.put(uuid, new ConcurrentHashMap<>(jobs));
        });
    }

    private String fmt(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    // ---- earning

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        load(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        joined.remove(e.getPlayer().getUniqueId()); // pending pay is still flushed
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (settings.getBoolean("jobs.ignore-placed")) synchronized (placed) { placed.put(key(e.getBlockPlaced()), Boolean.TRUE); }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        boolean wasPlaced;
        synchronized (placed) { wasPlaced = placed.remove(key(b)) != null; }
        if (wasPlaced && settings.getBoolean("jobs.ignore-placed")) return;
        if (b.getBlockData() instanceof Ageable crop && crop.getAge() < crop.getMaximumAge()) return; // unripe crops pay nothing
        earn(e.getPlayer(), JobCatalog.Action.BREAK, b.getType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        CreatureSpawnEvent.SpawnReason r = e.getSpawnReason();
        if (r == CreatureSpawnEvent.SpawnReason.SPAWNER || r == CreatureSpawnEvent.SpawnReason.SPAWNER_EGG) {
            e.getEntity().getPersistentDataContainer().set(spawnerKey, PersistentDataType.BYTE, (byte) 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        Player killer = dead.getKiller();
        if (killer == null || dead instanceof Player) return;
        if (!settings.getBoolean("jobs.pay-spawner-mobs") && OldName.has(dead.getPersistentDataContainer(), spawnerKey, PersistentDataType.BYTE)) return;
        earn(killer, JobCatalog.Action.KILL, dead.getType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(e.getCaught() instanceof Item item)) return;
        earn(e.getPlayer(), JobCatalog.Action.FISH, item.getItemStack().getType().name());
    }

    private static String key(Block b) {
        return b.getWorld().getName() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ();
    }

    private volatile java.util.function.Predicate<String> unpaidWorld = world -> false;

    /** Worlds (by name) where work earns nothing. */
    public void unpaidWorlds(java.util.function.Predicate<String> rule) {
        this.unpaidWorld = rule;
    }

    private void earn(Player player, JobCatalog.Action action, String name) {
        if (unpaidWorld.test(player.getWorld().getName())) return;
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) return;
        if (!player.hasPermission("cubora.jobs")) return;
        Map<String, Long> jobs = joined.get(player.getUniqueId());
        if (jobs == null || jobs.isEmpty()) return;
        UUID id = player.getUniqueId();
        for (Map.Entry<String, Long> job : jobs.entrySet()) {
            JobCatalog.Entry entry = JobCatalog.match(catalog.jobs().get(job.getKey()), action, name);
            if (entry == null) continue;
            int level = JobCatalog.level(job.getValue());
            long cents = JobCatalog.pay(entry.cents(), level, settings.getInt("jobs.level-bonus-percent"), settings.getInt("jobs.max-level"));
            cents = capped(id, cents);
            if (cents > 0) pendingCents.merge(id, cents, Long::sum);
            if (entry.xp() > 0) {
                pendingXp.computeIfAbsent(id, k -> new ConcurrentHashMap<>()).merge(job.getKey(), entry.xp(), Long::sum);
                job.setValue(job.getValue() + entry.xp());
            }
        }
    }

    /** Applies {@code jobs.hourly-cap} (whole currency units, 0 = none). */
    private long capped(UUID id, long cents) {
        long cap = settings.getInt("jobs.hourly-cap") * 100;
        if (cap <= 0) return cents;
        long hour = Instant.now().getEpochSecond() / 3600;
        long[] h = hourly.compute(id, (k, old) -> old == null || old[0] != hour ? new long[]{hour, 0} : old);
        synchronized (h) {
            long allowed = Math.max(0, Math.min(cents, cap - h[1]));
            h[1] += allowed;
            return allowed;
        }
    }

    /** Database thread: pays and records what was earned since the last flush. */
    private void flush() {
        for (UUID id : new ArrayList<>(pendingCents.keySet())) {
            Long cents = pendingCents.remove(id);
            if (cents != null && cents > 0) {
                try {
                    economy.deposit(id, Math.min(cents, Money.MAX_CENTS), "JOB_PAY", "system", "Jobs");
                } catch (RuntimeException e) {
                    plugin.getLogger().warning("Job pay could not be written: " + e.getMessage());
                }
            }
        }
        long seasonPercent = settings.getInt("jobs.season-xp-percent");
        for (UUID id : new ArrayList<>(pendingXp.keySet())) {
            Map<String, Long> xp = pendingXp.remove(id);
            if (xp == null) continue;
            long total = 0;
            for (Map.Entry<String, Long> e : xp.entrySet()) {
                long[] change = store.addXp(id, e.getKey(), e.getValue());
                if (change == null) continue;
                total += e.getValue();
                int before = JobCatalog.level(change[0]);
                int after = JobCatalog.level(change[1]);
                if (after > before) {
                    progression.tell(id, "§a[Jobs] " + e.getKey() + " level " + after + "! Your pay in this job went up.");
                    progression.best(id, Counters.JOB_LEVEL, after);
                }
            }
            progression.seasonXp(id, total * Math.max(0, seasonPercent) / 100);
        }
    }

    // ---- commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list" -> list(sender);
            case "join" -> change(sender, args, true);
            case "leave" -> change(sender, args, false);
            case "stats", "info" -> stats(sender);
            case "top" -> top(sender, args);
            default -> Msg.info(sender, "Usage: /jobs [list | join <job> | leave <job> | stats | top <job>]");
        }
        return true;
    }

    private void list(CommandSender sender) {
        if (catalog.jobs().isEmpty()) {
            Msg.info(sender, "No jobs are set up on this server.");
            return;
        }
        Msg.raw(sender, "§8§m      §r §bJobs §7(join up to " + settings.getInt("jobs.max-jobs") + ") §8§m      ");
        for (Map.Entry<String, List<JobCatalog.Entry>> job : catalog.jobs().entrySet()) {
            StringBuilder pays = new StringBuilder();
            for (JobCatalog.Entry e : job.getValue()) {
                if (pays.length() > 70) {
                    pays.append(", ...");
                    break;
                }
                if (pays.length() > 0) pays.append(", ");
                pays.append(e.target().toLowerCase(Locale.ROOT)).append(" ").append(fmt(e.cents()));
            }
            Msg.raw(sender, "§e" + job.getKey() + " §7- " + pays);
        }
        Msg.info(sender, "/jobs join <job> to start.");
    }

    private void change(CommandSender sender, String[] args, boolean join) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can have jobs.");
            return;
        }
        if (args.length != 2) {
            Msg.info(sender, "Usage: /jobs " + (join ? "join" : "leave") + " <job>");
            return;
        }
        String job = args[1].toLowerCase(Locale.ROOT);
        if (join && !catalog.jobs().containsKey(job)) {
            Msg.err(sender, "There is no job called " + job + ". See /jobs.");
            return;
        }
        UUID id = player.getUniqueId();
        int max = (int) settings.getInt("jobs.max-jobs");
        long now = Instant.now().getEpochSecond();
        Tasks.db(plugin, db, () -> {
            flush(); // pay and save xp first, so leaving never loses what was just earned elsewhere
            JobStore.Status s = join ? store.join(id, job, max, now) : store.leave(id, job);
            if (s == JobStore.Status.OK) joined.put(id, new ConcurrentHashMap<>(store.jobs(id)));
            return s;
        }, s -> {
            if (s == null) Msg.err(sender, "That didn't work (database error).");
            else switch (s) {
                case OK -> Msg.ok(sender, join ? "You are now a " + job + "." : "You left " + job + ". Its levels are gone.");
                case ALREADY -> Msg.err(sender, "You already have that job.");
                case LIMIT -> Msg.err(sender, "You can have at most " + max + " jobs. Leave one first.");
                case NOT_IN_JOB -> Msg.err(sender, "You don't have that job.");
            }
        });
    }

    private void stats(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have jobs.");
            return;
        }
        UUID id = player.getUniqueId();
        Tasks.db(plugin, db, () -> { flush(); return store.jobs(id); }, jobs -> {
            if (jobs == null || jobs.isEmpty()) {
                Msg.info(sender, "You have no job. See /jobs.");
                return;
            }
            for (Map.Entry<String, Long> j : jobs.entrySet()) {
                int level = JobCatalog.level(j.getValue());
                Msg.raw(sender, "§e" + j.getKey() + " §7level §f" + level + " §8(" + j.getValue() + "/" + JobCatalog.xpFor(level + 1) + " xp)");
            }
        });
    }

    private void top(CommandSender sender, String[] args) {
        if (args.length != 2) {
            Msg.info(sender, "Usage: /jobs top <job>");
            return;
        }
        String job = args[1].toLowerCase(Locale.ROOT);
        Tasks.db(plugin, db, () -> store.top(job, 10), rows -> {
            if (rows == null || rows.isEmpty()) {
                Msg.info(sender, "Nobody works as " + job + " yet.");
                return;
            }
            Msg.raw(sender, "§8§m      §r §bTop " + job + " §8§m      ");
            int rank = 0;
            for (JobStore.TopEntry e : rows) Msg.raw(sender, "§7" + (++rank) + ". §f" + e.name() + " §8- §elevel " + JobCatalog.level(e.xp()));
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) out.addAll(List.of("list", "join", "leave", "stats", "top"));
        else if (args.length == 2) out.addAll(catalog.jobs().keySet());
        String p = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.startsWith(p));
        return out;
    }

    /** For tests and /cubora reload. */
    Map<String, List<JobCatalog.Entry>> jobs() {
        return new HashMap<>(catalog.jobs());
    }
}
