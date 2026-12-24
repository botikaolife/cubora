package com.mcserver.discordbot.game.gameevent;

import com.mcserver.discordbot.OldName;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.arena.ArenasModule;
import com.mcserver.discordbot.game.arena.GameKind;
import com.mcserver.discordbot.game.arena.Match;
import com.mcserver.discordbot.game.arena.PlayRewards;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.gameevent.GameEvent.Entry;
import com.mcserver.discordbot.game.gameevent.GameEvent.Prize;
import com.mcserver.discordbot.game.gameevent.GameEvent.Repeat;
import com.mcserver.discordbot.game.gameevent.GameEvent.Status;
import com.mcserver.discordbot.game.progress.Counters;
import com.mcserver.discordbot.game.progress.Progression;
import com.mcserver.discordbot.game.progress.RewardSpec;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Places;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The {@code gameevents} module: planned and repeating server events with sign-up, reminders, rewards and results.
 * {@code /gameevent}. Main thread only, except where a method says otherwise.
 */
public final class EventsModule implements CommandExecutor, TabCompleter, Listener {

    public static final String JOIN = "cubora.gameevents";
    public static final String ADMIN = "cubora.gameevents.admin";
    private static final int MAX_OPEN = 50;
    private static final int PLACED_MEMORY = 50_000;
    private static final List<String> STAFF = List.of("create", "set", "here", "reward", "start", "end", "cancel", "rewards");

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final EventStore store;
    private final ArenasModule arenas;
    private final PlayRewards rewards;
    private final Progression progression;
    private final AuditLog audit;
    private final Predicate<String> running;
    private final NamespacedKey spawnerKey;
    private Consumer<GameEvent> onStart = e -> { };
    private Consumer<GameEvent> onEnd = e -> { };
    private final Map<Long, GameEvent> open = new LinkedHashMap<>();
    private final Map<Long, Runner> runners = new HashMap<>();
    /** Arena wins that gave season points today. */
    private final Map<UUID, Integer> winsToday = new HashMap<>();
    private LocalDate today;
    private final Map<String, Boolean> placed = new LinkedHashMap<>() {
        private static final long serialVersionUID = 1L;

        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) { return size() > PLACED_MEMORY; }
    };
    private BukkitTask timer;
    private long ticks;
    private long checked;

    public EventsModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, EventStore store, ArenasModule arenas, PlayRewards rewards,
                        Progression progression, AuditLog audit, Predicate<String> running) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
        this.arenas = arenas;
        this.rewards = rewards;
        this.progression = progression;
        this.audit = audit;
        this.running = running;
        this.spawnerKey = new NamespacedKey(plugin, "event_spawner_mob");
    }

    /** Whether a name is an item of this server version. */
    public static boolean isItem(String name) {
        Material m = Material.matchMaterial(name);
        return m != null && m.isItem();
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    /** Told when an event starts, and when one ends with a result. */
    public void listen(Consumer<GameEvent> started, Consumer<GameEvent> ended) {
        this.onStart = started;
        this.onEnd = ended;
    }

    public void start() {
        open.clear();
        runners.clear();
        for (GameEvent e : store.open()) open.put(e.id, e);
        checked = now();
        for (GameEvent e : List.copyOf(open.values())) {
            if (e.status != Status.RUNNING) continue;
            if (e.type.survivesRestart()) run(e);
            else cancel(e, "the server or the module was restarted");
        }
        timer = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 5, 5);
    }

    public void stop() {
        if (timer != null) timer.cancel();
        timer = null;
        for (GameEvent e : List.copyOf(open.values())) {
            Runner r = runners.remove(e.id);
            if (r == null) continue;
            r.stop();
            if (e.type.survivesRestart()) saveEntries(e);
            else close(e, Status.CANCELLED, "the server or the module was stopped");
        }
        open.clear();
    }

    // ---- what runners use

    Plugin plugin() {
        return plugin;
    }

    boolean running(String module) {
        return running.test(module);
    }

    boolean inArena(Player p) {
        return running("arenas") && arenas.playing(p);
    }

    void callOff(Match m) {
        arenas.callOff(m, "its event ended");
    }

    void tellAll(String text) {
        if (!settings.getBoolean("gameevents.announce")) return;
        for (Player p : Bukkit.getOnlinePlayers()) Msg.info(p, text);
    }

    // ---- the clock

    private void tick() {
        for (Runner r : List.copyOf(runners.values())) if (runners.get(r.event.id) == r) r.quick();
        if (++ticks % 4 != 0) return;
        long now = now();
        List<Integer> reminders = EventRules.minutes(settings.get("gameevents.reminder-minutes"));
        for (GameEvent e : List.copyOf(open.values())) {
            if (e.status == Status.RUNNING) {
                Runner r = runners.get(e.id);
                if (r != null) r.second();
                if (e.status == Status.RUNNING && r != null && e.minutes > 0 && now >= e.endsAt()) r.timeUp();
                if (ticks % 40 == 0) saveEntries(e);
                continue;
            }
            if (now >= e.startsAt) {
                due(e, now);
                continue;
            }
            int due = EventRules.reminder(e.startsAt, reminders, checked, now);
            if (due > 0) {
                tellAll("§f" + e.title + "§7 (" + e.type.label + ") starts in " + Durations.format(due * 60L) + ". " + e.entries.size() + " signed up: /gameevent join " + e.id);
                for (UUID u : e.entries.keySet()) ping(u);
            }
        }
        checked = now;
    }

    private static void ping(UUID u) {
        Player p = Bukkit.getPlayer(u);
        if (p != null) p.playSound(p.getLocation(), "minecraft:block.note_block.bell", 1f, 1f);
    }

    private void due(GameEvent e, long now) {
        boolean missed = now - e.startsAt > EventRules.LATE_SECONDS;
        again(e, now);
        if (missed) cancel(e, "the server was not running at that time");
        else if (!settings.getBoolean(e.type.settingKey())) cancel(e, e.type.label.toLowerCase(Locale.ROOT) + "s are switched off");
        else begin(e);
    }

    /** Plans the next time of a repeated event. */
    private void again(GameEvent e, long now) {
        if (e.repeat == Repeat.NONE) return;
        long next = EventRules.next(e.startsAt, e.repeat, zone(), now);
        GameEvent plan = e.copyPlan();
        Tasks.db(plugin, db, () -> store.again(plan, next, now), created -> {
            if (created != null && timer != null) open.put(created.id, created);
        });
        // The new one carries the plan on; this one happens once.
        e.repeat = Repeat.NONE;
    }

    private void begin(GameEvent e) {
        e.status = Status.RUNNING;
        e.startsAt = now();
        save(e);
        tellAll("§6" + e.title + "§7 (" + e.type.label + ") starts now! " + e.type.how);
        if (e.type == EventType.GOAL) tellAll("Goal: " + e.goal() + ".");
        for (UUID u : e.entries.keySet()) ping(u);
        run(e);
        if (e.status == Status.RUNNING) onStart.accept(e);
    }

    private void run(GameEvent e) {
        Runner r = switch (e.type) {
            case TOURNAMENT -> new TournamentRunner(e, this, arenas);
            case HUNT -> new HuntRunner(e, this);
            case GOAL -> new GoalRunner(e, this);
            case BOSS -> new BossRunner(e, this);
            case SEASON -> new SeasonRunner(e, this);
        };
        runners.put(e.id, r);
        String no;
        try {
            no = r.start();
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Event #" + e.id + " could not start: " + ex);
            no = "something went wrong (see the server log)";
        }
        if (no != null && e.status == Status.RUNNING) cancel(e, no);
    }

    // ---- the end

    /**
     * Ends a running event with its result. {@code reached} false means there is a result but no rewards (a goal
     * missed, a boss that got away).
     */
    void finish(GameEvent e, boolean reached, String text) {
        if (e.status != Status.RUNNING) return;
        Runner r = runners.remove(e.id);
        if (r != null) r.stop();
        List<List<UUID>> ranking = e.ranking();
        Map<UUID, String> names = new HashMap<>();
        e.entries.forEach((u, entry) -> names.put(u, entry.name));
        String podium = EventRules.podium(ranking, names::get, 3);
        String result = text + (text.isEmpty() || podium.isEmpty() ? "" : ". ") + podium;
        if (result.isEmpty()) result = "Nobody took part";
        close(e, Status.DONE, result);
        tellAll("§6" + e.title + "§7 is over. " + result + ".");
        onEnd.accept(e);
        if (!reached || ranking.isEmpty()) return;
        List<Prize> prizes = List.copyOf(e.prizes);
        db.async(() -> {
            for (int g = 0; g < ranking.size(); g++) {
                int place = EventRules.place(ranking, g);
                List<RewardSpec> forPlace = prizes.stream().filter(p -> p.place() == place).map(Prize::reward).toList();
                List<RewardSpec> forAll = prizes.stream().filter(p -> p.place() == 0).map(Prize::reward).toList();
                for (UUID u : ranking.get(g)) {
                    if (place <= 3) progression.add(u, Counters.EVENTS_PLACED, 1);
                    rewards.pay(u, forPlace, "event:" + e.id, "place " + place, "Place " + place + " in " + e.title);
                    rewards.pay(u, forAll, "event:" + e.id, "all", "Taking part in " + e.title);
                }
            }
        });
        if (e.type == EventType.SEASON) return;
        for (int g = 0; g < ranking.size(); g++) {
            long points = EventRules.points(EventRules.place(ranking, g), settings.getInt("gameevents.points-first"), settings.getInt("gameevents.points-second"),
                    settings.getInt("gameevents.points-third"), settings.getInt("gameevents.points-others"));
            for (UUID u : ranking.get(g)) seasonPoints(u, names.get(u), points);
        }
    }

    private void seasonPoints(UUID player, String name, long points) {
        if (points <= 0) return;
        for (GameEvent e : open.values()) if (e.type == EventType.SEASON && e.status == Status.RUNNING) e.score(player, name, points);
    }

    /** A match outside events was played to its end. */
    public void arenaResult(Match.Result r) {
        long points = settings.getInt("gameevents.points-arena-win");
        if (timer == null || r.eventId() != null || points <= 0 || r.names().size() < settings.getInt("arenas.reward-min-players")) return;
        if (!LocalDate.now().equals(today)) {
            today = LocalDate.now();
            winsToday.clear();
        }
        for (UUID u : r.standing().winners()) {
            if (winsToday.merge(u, 1, Integer::sum) <= settings.getInt("arenas.rewards-per-day")) seasonPoints(u, r.names().get(u), points);
        }
    }

    /** Calls an event off: no result and no rewards. */
    void cancel(GameEvent e, String why) {
        if (e.status != Status.RUNNING && e.status != Status.SCHEDULED) return;
        Runner r = runners.remove(e.id);
        e.status = Status.CANCELLED; // before cleaning up, so nothing in there ends it a second time
        if (r != null) r.stop();
        close(e, Status.CANCELLED, why);
        tellAll("§f" + e.title + "§7 was called off: " + why + ".");
    }

    private void close(GameEvent e, Status status, String result) {
        e.status = status;
        e.result = result;
        e.endedAt = now();
        saveEntries(e);
        save(e);
        open.remove(e.id);
    }

    private void save(GameEvent e) {
        Object[] row = EventStore.row(e);
        long id = e.id;
        db.async(() -> store.save(id, row));
    }

    private void saveEntries(GameEvent e) {
        Map<UUID, Entry> rows = EventStore.changed(e);
        long at = now();
        long id = e.id;
        if (!rows.isEmpty()) db.async(() -> store.saveEntries(id, rows, at));
    }

    // ---- what players do

    private void did(Player p, String task, String what) {
        if (!Runner.counts(p) || inArena(p)) return;
        for (Runner r : List.copyOf(runners.values())) r.did(p, task, what.toLowerCase(Locale.ROOT));
    }

    private static String key(Block b) {
        return b.getWorld().getName() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        placed.put(key(e.getBlockPlaced()), Boolean.TRUE);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        boolean wasPlaced = placed.remove(key(b)) != null;
        boolean crop = b.getBlockData() instanceof Ageable;
        if (crop && ((Ageable) b.getBlockData()).getAge() < ((Ageable) b.getBlockData()).getMaximumAge()) return;
        if (!wasPlaced || crop) did(e.getPlayer(), "mine", b.getType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.SPAWNER || e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.SPAWNER_EGG) {
            e.getEntity().getPersistentDataContainer().set(spawnerKey, PersistentDataType.BYTE, (byte) 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        for (Runner r : List.copyOf(runners.values())) r.damaged(e);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer != null && e.getEntity() instanceof Enemy && !OldName.has(e.getEntity().getPersistentDataContainer(), spawnerKey, PersistentDataType.BYTE)) {
            did(killer, "kill", e.getEntityType().name());
        }
        for (Runner r : List.copyOf(runners.values())) r.died(e.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH && e.getCaught() instanceof Item item) did(e.getPlayer(), "fish", item.getItemStack().getType().name());
    }

    // ---- signing up, also from Discord

    /** Signs a player up. Returns the answer for them. */
    public String signUp(long id, UUID player, String name) {
        GameEvent e = open.get(id);
        if (e == null) return "There is no open event with that number.";
        if (e.type == EventType.TOURNAMENT && e.status == Status.RUNNING) return e.title + " has already started.";
        if (e.entries.containsKey(player)) return "You are already signed up for " + e.title + ".";
        e.entry(player, name);
        saveEntries(e);
        return "You are signed up for " + e.title + "." + (e.status == Status.RUNNING ? " It is on right now." : " It starts " + EventRules.show(e.startsAt, zone())
                + (e.type == EventType.TOURNAMENT ? "; be on the Minecraft server then." : "."));
    }

    public String signOff(long id, UUID player) {
        GameEvent e = open.get(id);
        if (e == null || !e.entries.containsKey(player)) return "You are not signed up for that.";
        if (e.status == Status.RUNNING) return e.title + " is already running.";
        e.entries.remove(player);
        db.async(() -> store.removeEntry(id, player));
        return "You are no longer signed up for " + e.title + ".";
    }

    /** Reads events from the database; for other threads. */
    public EventStore store() {
        return store;
    }

    public ZoneId zone() {
        return EventRules.zone(settings.get("gameevents.timezone"));
    }

    // ---- commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        if (STAFF.contains(sub)) {
            if (sender.hasPermission(ADMIN)) staff(sender, sub, args);
            else Msg.err(sender, "You don't have permission to run events.");
            return true;
        }
        switch (sub) {
            case "list" -> list(sender);
            case "history" -> history(sender);
            case "info", "top", "join", "leave" -> {
                long id = id(args.length > 1 ? args[1] : "");
                if (id < 0) id = only(sub);
                if (id < 0) Msg.err(sender, "Usage: /gameevent " + sub + " <number>. The numbers are in /gameevent list.");
                else if (sub.equals("join") || sub.equals("leave")) {
                    if (!(sender instanceof Player p)) Msg.err(sender, "Only players can take part.");
                    else Msg.info(p, sub.equals("join") ? signUp(id, p.getUniqueId(), p.getName()) : signOff(id, p.getUniqueId()));
                } else if (open.containsKey(id)) {
                    show(sender, open.get(id), sub.equals("top"));
                } else {
                    long past = id;
                    Tasks.db(plugin, db, () -> store.find(past), e -> {
                        if (e == null) Msg.err(sender, "There is no event with that number.");
                        else show(sender, e, sub.equals("top"));
                    });
                }
            }
            default -> {
                Msg.info(sender, "/gameevent list | info <number> | join <number> | leave <number> | top <number> | history");
                if (sender.hasPermission(ADMIN)) {
                    Msg.info(sender, "Staff: /gameevent create <" + types() + "> <when> <title>, where when is now, 30m, 18:00 or 2026-12-24T18:00. Then set <number> <title|start|minutes|repeat|option> <value>,"
                            + " here <number>, reward <number> <place or all> <reward>, start, end, cancel and rewards <number>.");
                }
            }
        }
        return true;
    }

    private static String types() {
        return String.join("|", Arrays.stream(EventType.values()).map(EventType::id).toList());
    }

    private static long id(String text) {
        String n = text.replace("#", "");
        return n.matches("\\d{1,9}") ? Long.parseLong(n) : -1;
    }

    /** With just one event nobody has to type its number. */
    private long only(String sub) {
        List<Long> fit = open.values().stream().filter(e -> !sub.equals("top") || e.status == Status.RUNNING).map(e -> e.id).toList();
        return fit.size() == 1 ? fit.get(0) : -1;
    }

    private void list(CommandSender to) {
        if (open.isEmpty()) {
            Msg.info(to, "No events are planned." + (to.hasPermission(ADMIN) ? " Plan one with /gameevent create <" + types() + "> <when> <title>." : ""));
            return;
        }
        List<GameEvent> all = new ArrayList<>(open.values());
        all.sort(Comparator.comparingLong((GameEvent e) -> e.status == Status.RUNNING ? 0 : e.startsAt).thenComparingLong(e -> e.id));
        for (GameEvent e : all) Msg.info(to, "§f#" + e.id + " " + e.title + " §7" + e.type.label + ", " + state(e) + ", " + e.entries.size() + (e.status == Status.RUNNING ? " taking part" : " signed up"));
        Msg.info(to, "/gameevent info <number> tells more, /gameevent join <number> signs you up.");
    }

    private String state(GameEvent e) {
        long now = now();
        return switch (e.status) {
            case SCHEDULED -> "§e" + EventRules.show(e.startsAt, zone()) + " (in " + Durations.format(e.startsAt - now) + ")§7";
            case RUNNING -> "§arunning" + (e.minutes > 0 ? ", " + Durations.format(e.endsAt() - now) + " left" : "") + "§7";
            case DONE -> "over";
            case CANCELLED -> "called off";
        };
    }

    private void show(CommandSender to, GameEvent e, boolean top) {
        Msg.info(to, "§f#" + e.id + " " + e.title + " §7" + e.type.label + ", " + state(e));
        List<List<UUID>> ranking = e.ranking();
        if (!top) {
            Msg.info(to, e.type.how);
            if (e.type == EventType.GOAL) Msg.info(to, "Goal: " + e.goal() + ". So far " + e.total() + ".");
            if (e.type == EventType.TOURNAMENT) Msg.info(to, "Game: " + GameKind.find(e.option("game")).label + ".");
            SavedLocation place = e.type.hasPlace() ? Places.read(e.option("place")) : null;
            if (place != null) Msg.info(to, "Place: " + place.describe() + ".");
            for (Prize p : e.prizes) Msg.info(to, (p.place() == 0 ? "Everyone who takes part" : "Place " + p.place()) + ": §e" + p.reward().describe(config.currencySymbol()));
            if (e.repeat != Repeat.NONE) Msg.info(to, "Repeats " + e.repeat.name().toLowerCase(Locale.ROOT) + ".");
            if (e.status == Status.SCHEDULED && !e.entries.isEmpty()) {
                Msg.info(to, "Signed up: " + String.join(", ", e.entries.values().stream().limit(30).map(x -> x.name).toList()) + (e.entries.size() > 30 ? " and more" : "") + ".");
            }
        }
        if (!e.result.isEmpty()) Msg.info(to, "Result: " + e.result + ".");
        if (ranking.isEmpty()) {
            if (top) Msg.info(to, "Nobody has a place yet.");
            return;
        }
        int shown = 0;
        for (int g = 0; g < ranking.size() && shown < 10; g++) {
            for (UUID u : ranking.get(g)) {
                if (shown++ == 10) break;
                Entry entry = e.entries.get(u);
                Msg.info(to, EventRules.place(ranking, g) + ". §f" + entry.name + (e.type == EventType.TOURNAMENT ? "" : " §7" + entry.score + " " + unit(e.type)));
            }
        }
    }

    static String unit(EventType type) {
        return switch (type) {
            case HUNT -> "found";
            case BOSS -> "damage";
            case SEASON -> "points";
            default -> "done";
        };
    }

    private void history(CommandSender to) {
        Tasks.db(plugin, db, () -> store.past(10), past -> {
            if (past == null || past.isEmpty()) Msg.info(to, "No event is over yet.");
            else for (GameEvent e : past) Msg.info(to, "§f#" + e.id + " " + e.title + " §7" + EventRules.show(e.endedAt, zone()) + ", " + state(e) + ": " + e.result);
        });
    }

    // ---- staff

    private void log(CommandSender by, String action, GameEvent e, String detail) {
        audit.record(by.getName(), "gameevent." + action, "#" + e.id + " " + e.title, detail);
    }

    private void staff(CommandSender sender, String sub, String[] args) {
        if (sub.equals("create")) {
            create(sender, args);
            return;
        }
        long id = id(args.length > 1 ? args[1] : "");
        if (sub.equals("rewards")) {
            Tasks.db(plugin, db, () -> rewards.paid("event:" + id, 50), rows -> {
                if (rows == null || rows.isEmpty()) Msg.info(sender, "Nothing was paid for that event.");
                else for (PlayRewards.Paid p : rows) Msg.info(sender, "§f" + p.player() + " §7" + p.reward() + " (" + EventRules.show(p.at(), zone()) + ")");
            });
            return;
        }
        GameEvent e = open.get(id);
        if (e == null) {
            Msg.err(sender, "There is no planned or running event with that number.");
            return;
        }
        boolean planned = e.status == Status.SCHEDULED;
        switch (sub) {
            case "set" -> {
                if (!planned) Msg.err(sender, "It is already running. Only planned events can be changed.");
                else set(sender, e, args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "", Lookup.rest(args, 3));
            }
            case "here" -> {
                if (!(sender instanceof Player p)) Msg.err(sender, "Only players can do that: it uses the place where you stand.");
                else if (!planned || !e.type.hasPlace()) Msg.err(sender, planned ? "That event has no place." : "It is already running.");
                else {
                    e.options.put("place", Places.write(SavedLocation.of(p.getLocation())));
                    save(e);
                    log(sender, "set", e, "place " + SavedLocation.of(p.getLocation()).describe());
                    Msg.ok(sender, e.title + " happens where you stand.");
                }
            }
            case "reward" -> reward(sender, e, args);
            case "start" -> {
                if (!planned) {
                    Msg.err(sender, "It is already running.");
                    return;
                }
                if (!settings.getBoolean(e.type.settingKey())) {
                    Msg.err(sender, "That kind of event is switched off: /settings set " + e.type.settingKey() + " on");
                    return;
                }
                log(sender, "start", e, "");
                Msg.ok(sender, "Starting " + e.title + ".");
                again(e, now()); // a repeated event keeps its rhythm
                begin(e);
            }
            case "end" -> {
                if (planned || e.type == EventType.TOURNAMENT) {
                    Msg.err(sender, planned ? "It has not started. /gameevent cancel " + e.id + " removes it." : "A tournament ends with its final. /gameevent cancel " + e.id + " calls it off.");
                    return;
                }
                log(sender, "end", e, "");
                runners.get(e.id).timeUp();
            }
            default -> {
                log(sender, "cancel", e, Lookup.rest(args, 2));
                cancel(e, args.length > 2 ? Lookup.rest(args, 2) : "staff called it off");
                Msg.ok(sender, "Called off. Nobody gets a reward" + (e.repeat == Repeat.NONE ? "." : ", and it does not repeat."));
            }
        }
    }

    private void create(CommandSender sender, String[] args) {
        EventType type = args.length > 1 ? EventType.find(args[1]) : null;
        Long at = args.length > 2 ? EventRules.when(args[2], now(), zone()) : null;
        String title = Lookup.rest(args, 3);
        if (type == null || title.isEmpty()) {
            Msg.info(sender, "Usage: /gameevent create <" + types() + "> <when> <title>");
            return;
        }
        if (at == null) {
            Msg.err(sender, "Write the time as now, 30m, 2h, 18:00 or 2026-12-24T18:00 (time zone " + zone() + "), not in the past.");
            return;
        }
        if (!title(sender, title)) return;
        if (!settings.getBoolean(type.settingKey())) {
            Msg.err(sender, "That kind of event is switched off: /settings set " + type.settingKey() + " on");
            return;
        }
        if (open.size() >= MAX_OPEN) {
            Msg.err(sender, "There are already " + MAX_OPEN + " open events.");
            return;
        }
        // "now" waits for staff to set it up, and starts with /gameevent start.
        boolean hold = args[2].equalsIgnoreCase("now");
        long startsAt = hold ? now() + 900 : at;
        SavedLocation place = SavedLocation.of(sender instanceof Player p ? p.getLocation() : Bukkit.getWorlds().get(0).getSpawnLocation());
        String by = sender.getName();
        Tasks.db(plugin, db, () -> store.create(type, title, startsAt, by, now()), e -> {
            if (e == null || timer == null) {
                Msg.err(sender, "The event could not be stored.");
                return;
            }
            if (type.hasPlace()) e.options.put("place", Places.write(place));
            open.put(e.id, e);
            save(e);
            log(sender, "create", e, type.label);
            Msg.ok(sender, "Planned " + e.title + " as #" + e.id + " for " + EventRules.show(e.startsAt, zone()) + "."
                    + (type.hasPlace() ? " It happens at " + place.describe() + "; /gameevent here " + e.id + " changes that." : ""));
            if (!type.defaults.isEmpty()) Msg.info(sender, "Settings: " + settingsOf(e) + ". Change one with /gameevent set " + e.id + " <option> <value>.");
            Msg.info(sender, "Rewards: /gameevent reward " + e.id + " 1 MONEY 500" + (hold ? ". Start it with /gameevent start " + e.id + ", or it starts by itself in 15 minutes." : ""));
        });
    }

    private static String settingsOf(GameEvent e) {
        return String.join(", ", e.type.defaults.keySet().stream().sorted().map(k -> k + " " + e.option(k)).toList());
    }

    private static boolean title(CommandSender sender, String title) {
        if (title.length() <= 48 && title.indexOf('§') < 0 && title.indexOf('\n') < 0) return true;
        Msg.err(sender, "A title has at most 48 characters and no colour codes.");
        return false;
    }

    private void set(CommandSender sender, GameEvent e, String key, String value) {
        switch (key) {
            case "title" -> {
                if (value.isEmpty() || !title(sender, value)) return;
                e.title = value;
            }
            case "start" -> {
                Long at = EventRules.when(value, now(), zone());
                if (at == null) {
                    Msg.err(sender, "Write the time as 30m, 18:00 or 2026-12-24T18:00 (time zone " + zone() + "), not in the past.");
                    return;
                }
                e.startsAt = at;
            }
            case "minutes" -> {
                if (e.type == EventType.TOURNAMENT) {
                    Msg.err(sender, "A tournament lasts until its final is played.");
                    return;
                }
                if (!value.matches("\\d{1,6}") || Integer.parseInt(value) < 1 || Integer.parseInt(value) > 366 * 1440) {
                    Msg.err(sender, "Use a number of minutes from 1 to " + 366 * 1440 + ".");
                    return;
                }
                e.minutes = Integer.parseInt(value);
            }
            case "repeat" -> {
                Repeat r = GameEvent.repeat(value.toLowerCase(Locale.ROOT));
                if (r == null) {
                    Msg.err(sender, "Use none, daily or weekly.");
                    return;
                }
                e.repeat = r;
            }
            default -> {
                String clean = value.toLowerCase(Locale.ROOT);
                String no = e.type.problem(key, clean);
                if (no != null) {
                    Msg.err(sender, no + " Every event also has title, start, minutes and repeat.");
                    return;
                }
                e.options.put(key, clean);
            }
        }
        save(e);
        log(sender, "set", e, key + " " + value);
        Msg.ok(sender, "Saved: " + key + " " + (key.equals("start") ? EventRules.show(e.startsAt, zone()) : value) + ".");
    }

    private void reward(CommandSender sender, GameEvent e, String[] args) {
        String place = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "";
        if (place.equals("clear")) {
            e.prizes.clear();
            save(e);
            log(sender, "reward", e, "cleared");
            Msg.ok(sender, "All rewards of " + e.title + " removed.");
            return;
        }
        int n = place.equals("all") ? 0 : place.matches("[1-9]\\d?") ? Integer.parseInt(place) : -1;
        RewardSpec spec = n < 0 ? null : RewardSpec.parse(args, 3, EventsModule::isItem);
        if (spec == null) {
            Msg.info(sender, "Usage: /gameevent reward " + e.id + " <place|all> MONEY <amount> | ITEM <MATERIAL> <count> | KEY <crate> <count> | XP <season xp>, or clear");
            return;
        }
        if (e.prizes.size() >= 30) {
            Msg.err(sender, "30 rewards are enough for one event.");
            return;
        }
        if (e.prizes.contains(new Prize(n, spec))) {
            Msg.err(sender, "That reward is already there. For more, remove it with clear and set a higher amount.");
            return;
        }
        e.prizes.add(new Prize(n, spec));
        save(e);
        String text = spec.describe(config.currencySymbol());
        log(sender, "reward", e, place + " " + text);
        Msg.ok(sender, (n == 0 ? "Everyone who takes part" : "Place " + n) + " gets " + text + "." + (spec.type() == RewardSpec.Type.MONEY && !running("economy")
                ? " The economy is switched off, so it is only paid if that is on when the event ends." : ""));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        boolean staff = sender.hasPermission(ADMIN);
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            out.addAll(List.of("list", "info", "join", "leave", "top", "history", "help"));
            if (staff) out.addAll(STAFF);
        } else if (sub.equals("create") && staff) {
            if (args.length == 2) for (EventType t : EventType.values()) out.add(t.id());
            if (args.length == 3) out.addAll(List.of("now", "30m", "2h", "18:00"));
        } else if (args.length == 2) {
            if (!STAFF.contains(sub) || staff) for (long id : open.keySet()) out.add(String.valueOf(id));
        } else if (staff && open.get(id(args[1])) != null) {
            GameEvent e = open.get(id(args[1]));
            if (sub.equals("set") && args.length == 3) {
                out.addAll(List.of("title", "start", "minutes", "repeat"));
                out.addAll(e.type.defaults.keySet());
            } else if (sub.equals("set") && args.length == 4) {
                switch (args[2].toLowerCase(Locale.ROOT)) {
                    case "repeat" -> out.addAll(List.of("none", "daily", "weekly"));
                    case "game" -> { for (GameKind g : GameKind.values()) if (g.oneWinner()) out.add(g.id()); }
                    case "mob" -> out.addAll(EventType.BOSSES);
                    case "do" -> out.addAll(EventType.TASKS);
                    default -> { }
                }
            } else if (sub.equals("reward")) {
                if (args.length == 3) out.addAll(List.of("1", "2", "3", "all", "clear"));
                if (args.length == 4) out.addAll(List.of("MONEY", "ITEM", "KEY", "XP"));
            }
        }
        return Lookup.matching(out, args);
    }
}
