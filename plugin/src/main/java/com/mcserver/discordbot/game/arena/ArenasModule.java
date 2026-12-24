package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.group.AskLimits;
import com.mcserver.discordbot.game.group.Clickable;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.mode.BlockJobs;
import com.mcserver.discordbot.game.mode.KeptState;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.progress.Counters;
import com.mcserver.discordbot.game.progress.Progression;
import com.mcserver.discordbot.game.progress.RewardSpec;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.hook.Outside;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Names;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The {@code arenas} module: arenas staff set up, lines to wait in, matches, watching, challenges and records.
 * {@code /arena} and {@code /duel}. Main thread only, except where a method says otherwise.
 */
public final class ArenasModule implements CommandExecutor, TabCompleter {

    public static final String PLAY = "cubora.arenas";
    public static final String ADMIN = "cubora.arenas.admin";
    private static final long INVITE_MILLIS = 60_000;
    private static final List<String> EDITS = List.of("pos1", "pos2", "selection", "spawn", "clearspawns", "watch", "out", "floor", "checkpoint", "clearcheckpoints",
            "finish", "redspawn", "bluespawn", "redflag", "blueflag", "goal", "kit", "clearkit", "min", "max", "time");

    private final Plugin plugin;
    private final Outside outside;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final ArenaStore store;
    private final PlayerKeeper keeper;
    private final PlayRewards rewards;
    private final Progression progression;
    private final AuditLog audit;
    private final BlockJobs blocks;
    private final Function<Player, String> busyElsewhere;
    private final Map<Long, Arena> arenas = new HashMap<>();
    private final Map<Long, Match> matches = new HashMap<>();
    private final QueueBook queue = new QueueBook();
    /** Seconds until a waiting line starts, for lines with enough players. */
    private final Map<Long, Integer> starting = new HashMap<>();
    /** Arenas being built or repaired, and arenas an event keeps for itself. */
    private final Set<Long> working = new HashSet<>();
    private final Set<Long> reserved = new HashSet<>();
    private final AskLimits<UUID> duels = new AskLimits<>(INVITE_MILLIS, INVITE_MILLIS);
    private final Confirm confirm = new Confirm();
    private Consumer<Match.Result> onResult = r -> { };
    private Function<UUID, Object> partyOf = u -> null;
    private BukkitTask ticker;
    private BukkitTask clock;

    /** @param busyElsewhere why a player can't join a match right now (a fight, a trade, creative items ...), or null */
    public ArenasModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, ArenaStore store, PlayerKeeper keeper, PlayRewards rewards,
                        Progression progression, AuditLog audit, Function<Player, String> busyElsewhere, Outside outside) {
        this.outside = outside;
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
        this.keeper = keeper;
        this.rewards = rewards;
        this.progression = progression;
        this.audit = audit;
        this.blocks = new BlockJobs(plugin);
        this.busyElsewhere = busyElsewhere;
    }

    public List<Listener> listeners() {
        return List.of(new ArenaListener(this));
    }

    /** Called on the main thread for every match that was played to its end. */
    public void onResult(Consumer<Match.Result> listener) {
        this.onResult = listener;
    }

    /** What party a player is in, any object or null. Its members stay on one team where the numbers allow it. */
    public void parties(Function<UUID, Object> partyOf) {
        this.partyOf = partyOf;
    }

    private List<List<UUID>> together(Set<UUID> players) {
        Map<Object, List<UUID>> groups = new HashMap<>();
        for (UUID u : players) {
            Object party = partyOf.apply(u);
            groups.computeIfAbsent(party == null ? u : party, k -> new ArrayList<>()).add(u);
        }
        return List.copyOf(groups.values());
    }

    public void start() {
        arenas.clear();
        for (Arena a : store.load()) arenas.put(a.id, a);
        for (long id : store.dirty()) if (arenas.get(id) != null && arenas.get(id).floor != null) repair(arenas.get(id));
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Match m : List.copyOf(matches.values())) m.tick();
        }, 1, 1);
        clock = Bukkit.getScheduler().runTaskTimer(plugin, this::second, 20, 20);
    }

    public void stop() {
        if (ticker != null) ticker.cancel();
        if (clock != null) clock.cancel();
        ticker = null;
        clock = null;
        for (Match m : List.copyOf(matches.values())) m.callOff("arenas were switched off");
        matches.clear();
        keeper.releaseAll();
        blocks.stop();
        queue.clear();
        starting.clear();
        working.clear();
        reserved.clear();
        duels.clear();
    }

    /** A crash left holes in this floor. The arena opens again when it is whole. */
    private void repair(Arena a) {
        World world = Bukkit.getWorld(a.world);
        Region r = a.region();
        if (world == null || r == null) return;
        working.add(a.id);
        Material m = Material.matchMaterial(a.floor.material);
        blocks.box(world, r.x1(), r.y1(), r.z1(), r.x2(), r.y2(), r.z2(), (x, y, z) -> a.floor.has(x, y, z) ? m : null, () -> {
            working.remove(a.id);
            db.async(() -> store.dirty(a.id, false));
        });
    }

    // ---- what the listener and other modules ask

    PlayerKeeper keeper() {
        return keeper;
    }

    Match matchOf(UUID player) {
        for (Match m : matches.values()) if (m.has(player)) return m;
        return null;
    }

    /** Plays or watches in an arena right now. */
    public boolean playing(Player p) {
        return matchOf(p.getUniqueId()) != null;
    }

    public void callOff(Match m, String why) {
        m.callOff(why);
    }

    boolean allowsCommand(String word) {
        String name = word.startsWith("cubora:") ? word.substring("cubora:".length()) : word;
        if (name.equals("arena") || name.equals("arenas") || name.equals("minigame")) return true;
        for (String s : settings.get("arenas.commands").split(",")) if (s.strip().equalsIgnoreCase(name)) return true;
        return false;
    }

    /** True for a block of an arena players may not change. */
    boolean guarded(Block b) {
        if (arenas.isEmpty() || !settings.getBoolean("arenas.protect")) return false;
        for (Arena a : arenas.values()) {
            if (a.world.equals(b.getWorld().getName()) && a.region() != null && a.region().hasBlock(b.getX(), b.getY(), b.getZ())) return true;
        }
        return false;
    }

    /** The player disconnected. */
    void gone(Player p) {
        unqueue(p.getUniqueId());
        Match m = matchOf(p.getUniqueId());
        if (m != null) m.forget(p);
    }

    private boolean on(GameKind game) {
        return settings.getBoolean(game.settingKey());
    }

    /** Open, not in use, its game switched on and its world loaded. */
    public boolean isFree(Arena a) {
        return usable(a) && !matches.containsKey(a.id);
    }

    private boolean usable(Arena a) {
        return a.open && on(a.game) && !working.contains(a.id) && Bukkit.getWorld(a.world) != null;
    }

    public List<Arena> openFor(GameKind game) {
        List<Arena> out = new ArrayList<>();
        for (Arena a : arenas.values()) if (a.game == game && usable(a)) out.add(a);
        return out;
    }

    /** Keeps arenas for an event: nobody else can join them until {@link #release}. Matches there are played to their end. */
    public void reserve(Collection<Arena> which) {
        for (Arena a : which) {
            reserved.add(a.id);
            starting.remove(a.id);
            for (UUID u : queue.clear(a.id)) tell(u, "An event uses " + a.name + " now, so the line is closed.");
        }
    }

    public void release(Collection<Arena> which) {
        for (Arena a : which) reserved.remove(a.id);
    }

    /** Why this player can't start a match right now, or null. */
    public String refusal(Player p) {
        if (keeper.busy(p) || matchOf(p.getUniqueId()) != null) return "You are already in an arena.";
        if (p.isDead()) return "You are dead right now.";
        if (!p.hasPermission(PLAY)) return "You don't have permission to play in arenas.";
        return busyElsewhere.apply(p);
    }

    /**
     * Starts a match with these players. The arena must be free. {@code done} hears how it went, also when it was
     * called off.
     */
    public Match play(Arena a, List<Player> players, Long eventId, Consumer<Match.Result> done) {
        for (Player p : players) unqueue(p.getUniqueId());
        starting.remove(a.id);
        Match match = new Match(a, Bukkit.getWorld(a.world), eventId, keeper, new Match.Rules((int) settings.getInt("arenas.countdown-seconds"),
                (int) settings.getInt("arenas.hide-seconds"), (int) settings.getInt("arenas.respawn-seconds"), (int) settings.getInt("arenas.flag-return-seconds"),
                settings.getBoolean("arenas.watch-after-out")), this::together, result -> {
            matches.remove(a.id);
            if (a.game.breaksFloor()) db.async(() -> store.dirty(a.id, false));
            if (result.decided()) finished(result);
            if (done != null) done.accept(result);
        });
        matches.put(a.id, match);
        if (a.game.breaksFloor()) db.async(() -> store.dirty(a.id, true));
        match.prepare(players);
        return match;
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    private void finished(Match.Result r) {
        List<UUID> winners = r.standing().winners();
        ArenaStore.Played played = new ArenaStore.Played(r.arena().name, r.arena().game, r.seconds(), r.eventId(), r.names(), r.standing().places(), r.times());
        List<RewardSpec> prizes = winRewards(r.arena().game);
        long limit = settings.getInt("arenas.rewards-per-day");
        boolean enough = r.names().size() >= settings.getInt("arenas.reward-min-players");
        long midnight = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toEpochSecond();
        db.async(() -> {
            long id = store.record(played, now());
            for (UUID u : winners) {
                progression.add(u, Counters.MATCHES_WON, 1);
                // Inside an event the event has its own rewards.
                if (r.eventId() == null && enough && !prizes.isEmpty() && rewards.matchesPaidSince(u, midnight) < limit) {
                    rewards.pay(u, prizes, "match:" + id, "win", "You won " + r.arena().game.label);
                }
            }
        });
        if (r.eventId() == null && !winners.isEmpty() && settings.getBoolean("arenas.announce")) {
            Bukkit.broadcast(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(
                    "§8[§b" + r.arena().game.label + "§8] §f" + String.join(", ", winners.stream().map(r.names()::get).toList()) + " §7won in " + r.arena().name + "."));
        }
        onResult.accept(r);
    }

    /** {@code gameplay.arenas.win-rewards}: lines of {@code <game or any> <reward>}. */
    private List<RewardSpec> winRewards(GameKind game) {
        List<RewardSpec> out = new ArrayList<>();
        for (String line : config.strings("arenas.win-rewards")) {
            String[] words = line.trim().split("\\s+");
            RewardSpec r = RewardSpec.parse(words, 1, name -> Material.matchMaterial(name) != null);
            if (r == null || !words[0].equalsIgnoreCase("any") && GameKind.find(words[0]) == null) plugin.getLogger().warning("Arena reward skipped: \"" + line + "\"");
            else if (words[0].equalsIgnoreCase("any") || GameKind.find(words[0]) == game) out.add(r);
        }
        return out;
    }

    // ---- lines

    private static void tell(UUID u, String text) {
        Player p = Bukkit.getPlayer(u);
        if (p != null) Msg.info(p, text);
    }

    void wentAway(Player p) {
        Long arena = queue.of(p.getUniqueId());
        if (arena == null) return;
        unqueue(p.getUniqueId());
        Msg.info(p, "You left the line, because you went to another world.");
    }

    private void unqueue(UUID player) {
        Long arena = queue.leave(player);
        if (arena == null) return;
        Arena a = arenas.get(arena);
        if (a != null && queue.size(arena) < a.min && starting.remove(arena) != null) {
            for (UUID u : queue.waiting(arena)) tell(u, "Someone left the line, so " + a.name + " waits for more players.");
        }
    }

    /** Every second: lines with enough players count down and start. */
    private void second() {
        for (Arena a : List.copyOf(arenas.values())) {
            int size = queue.size(a.id);
            if (size == 0) continue;
            if (!usable(a)) {
                starting.remove(a.id);
                for (UUID u : queue.clear(a.id)) tell(u, a.name + " was closed.");
                continue;
            }
            if (size < a.min || !isFree(a)) continue;
            int wait = (int) settings.getInt("arenas.start-seconds");
            int left = starting.getOrDefault(a.id, wait + 1) - 1;
            if (size >= a.max) left = Math.min(left, 3);
            starting.put(a.id, left);
            if (left > 0) {
                if (left == wait || left == 10 || left <= 3) for (UUID u : queue.waiting(a.id)) tell(u, a.name + " starts in " + left + (left == 1 ? " second." : " seconds."));
                continue;
            }
            starting.remove(a.id);
            List<Player> players = new ArrayList<>();
            for (UUID u : queue.take(a.id, a.max)) {
                Player p = Bukkit.getPlayer(u);
                String no = p == null ? "" : refusal(p);
                if (no == null) players.add(p);
                else if (p != null) Msg.err(p, no + " You left the line for " + a.name + ".");
            }
            if (players.size() >= a.min) play(a, players, null, null);
            else for (Player p : players) queue.join(p.getUniqueId(), a.id);
        }
    }

    private void join(Player p, Arena a) {
        String no = refusal(p);
        if (no != null) {
            Msg.err(p, no);
            return;
        }
        if (!usable(a)) {
            Msg.err(p, a.name + " is closed right now.");
            return;
        }
        if (reserved.contains(a.id)) {
            Msg.err(p, a.name + " is kept for an event right now.");
            return;
        }
        if (Long.valueOf(a.id).equals(queue.of(p.getUniqueId()))) {
            Msg.info(p, "You are already in the line for " + a.name + ". /arena leave takes you out.");
            return;
        }
        unqueue(p.getUniqueId());
        queue.join(p.getUniqueId(), a.id);
        int n = queue.size(a.id);
        Msg.ok(p, "You are in the line for " + a.name + " (" + a.game.label + "), " + n + " waiting" + (n < a.min ? ", " + (a.min - n) + " more needed." : "."));
        for (UUID u : queue.waiting(a.id)) if (!u.equals(p.getUniqueId())) tell(u, p.getName() + " joined the line for " + a.name + " (" + n + ").");
        if (n == 1 && a.min > 1 && settings.getBoolean("arenas.announce")) {
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (other != p && refusal(other) == null) Msg.info(other, p.getName() + " is waiting to play " + a.game.label + ". Join with /arena join " + a.name);
            }
        }
    }

    /** The arena called this, or the best one for a game called this: the fullest line that still has room, else any. */
    private Arena pick(String text) {
        Arena named = named(text);
        if (named != null) return named;
        GameKind game = GameKind.find(text);
        if (game == null) return null;
        return openFor(game).stream().filter(a -> !reserved.contains(a.id))
                .max(Comparator.comparing((Arena a) -> queue.size(a.id) < a.max).thenComparing(this::isFree).thenComparingInt(a -> queue.size(a.id)).thenComparing(a -> -a.id))
                .orElse(null);
    }

    private Arena named(String name) {
        for (Arena a : arenas.values()) if (a.name.equalsIgnoreCase(name)) return a;
        return null;
    }

    // ---- commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("duel")) {
            if (sender instanceof Player p) duel(p, args);
            else Msg.err(sender, "Only players can duel.");
            return true;
        }
        String sub = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);
        String arg = args.length > 1 ? args[1] : "";
        switch (sub) {
            case "list" -> list(sender);
            case "top" -> top(sender, arg);
            case "help" -> help(sender);
            case "stop", "delete", "open", "close", "info", "edit", "create", "build" -> {
                if (!sender.hasPermission(ADMIN)) Msg.err(sender, "You don't have permission to manage arenas.");
                else manage(sender, sub, args);
            }
            default -> {
                if (!(sender instanceof Player p)) {
                    list(sender);
                    return true;
                }
                switch (sub) {
                    case "menu" -> menu(p);
                    case "join" -> {
                        Arena a = pick(arg);
                        if (a == null) Msg.err(p, arg.isEmpty() ? "Usage: /arena join <arena or game>" : "There is no open arena for that. See /arena list.");
                        else join(p, a);
                    }
                    case "leave" -> leave(p);
                    case "watch" -> watch(p, arg);
                    case "stats" -> stats(p);
                    default -> help(p);
                }
            }
        }
        return true;
    }

    private void help(CommandSender to) {
        Msg.info(to, "/arena | join <arena or game> | leave | watch <arena> | stats | top <game> | list. Challenge someone: /duel <player>");
        if (to.hasPermission(ADMIN)) {
            Msg.info(to, "Staff: /arena build <name> <game> makes a ready arena above you. Your own map: /arena create <name> <game>, then /arena edit <name> <"
                    + String.join("|", EDITS) + ">, then /arena open <name>. Also info, close, stop and delete.");
        }
    }

    private void leave(Player p) {
        Match m = matchOf(p.getUniqueId());
        if (m != null) {
            m.leave(p);
            Msg.ok(p, "You left the arena.");
        } else if (queue.of(p.getUniqueId()) != null) {
            unqueue(p.getUniqueId());
            Msg.ok(p, "You left the line.");
        } else {
            Msg.err(p, "You are not in an arena or a line.");
        }
    }

    private void watch(Player p, String name) {
        Arena a = named(name);
        Match m = a == null ? null : matches.get(a.id);
        String no = refusal(p);
        if (m == null || m.phase() == Match.Phase.PREPARING || m.phase() == Match.Phase.OVER) Msg.err(p, a == null ? "Usage: /arena watch <arena>" : "Nobody is playing in " + a.name + " right now.");
        else if (no != null) Msg.err(p, no);
        else {
            unqueue(p.getUniqueId());
            m.watch(p);
        }
    }

    private String state(Arena a) {
        Match m = matches.get(a.id);
        if (m != null) return "§e" + (m.phase() == Match.Phase.RUNNING ? m.playing() + " playing" : "starting") + (queue.size(a.id) > 0 ? ", " + queue.size(a.id) + " waiting" : "");
        if (!a.open) return "§cclosed";
        if (!usable(a)) return working.contains(a.id) ? "§cbeing built" : "§cswitched off";
        if (reserved.contains(a.id)) return "§dkept for an event";
        return "§a" + queue.size(a.id) + " waiting";
    }

    private List<Arena> sorted() {
        List<Arena> all = new ArrayList<>(arenas.values());
        all.sort(Comparator.comparing((Arena a) -> a.game).thenComparing(a -> a.name.toLowerCase(Locale.ROOT)));
        return all;
    }

    private void list(CommandSender to) {
        if (arenas.isEmpty()) {
            Msg.info(to, "There are no arenas yet." + (to.hasPermission(ADMIN) ? " Make one with /arena build <name> <game>." : ""));
            return;
        }
        for (Arena a : sorted()) if (a.open || to.hasPermission(ADMIN)) Msg.info(to, "§f" + a.name + " §7" + a.game.label + ", " + a.min + " to " + a.max + " players: " + state(a));
    }

    private void menu(Player p) {
        if (arenas.values().stream().noneMatch(this::usable)) {
            list(p);
            return;
        }
        MenuManager.open(p, MenuManager.paged("Arenas", () -> {
            List<MenuManager.Entry> entries = new ArrayList<>();
            for (Arena a : sorted()) {
                if (!usable(a)) continue;
                boolean running = matches.containsKey(a.id);
                entries.add(new MenuManager.Entry(Items.make(Material.valueOf(a.game.icon), 1, "§b" + a.name, List.of("§7" + a.game.label + ", " + a.min + " to " + a.max + " players",
                        "§7" + a.game.how, state(a), "§eLeft click to join" + (running ? ", right click to watch" : ""))), e -> {
                    MenuManager.close(p);
                    if (e.isRightClick() && running) watch(p, a.name);
                    else join(p, a);
                }));
            }
            return entries;
        }));
    }

    private void stats(Player p) {
        UUID u = p.getUniqueId();
        Tasks.db(plugin, db, () -> store.stats(u), rows -> {
            if (rows == null || rows.isEmpty()) {
                Msg.info(p, "You have not finished a match yet.");
                return;
            }
            for (ArenaStore.Stat s : rows) {
                Msg.info(p, "§f" + s.game().label + "§7: " + s.won() + " won of " + s.played() + (s.best() > 0 ? ", best " + Match.seconds(s.best()) : ""));
            }
        });
    }

    private void top(CommandSender to, String name) {
        GameKind game = GameKind.find(name);
        if (game == null) {
            Msg.info(to, "Usage: /arena top <" + String.join("|", Arrays.stream(GameKind.values()).map(GameKind::id).toList()) + ">");
            return;
        }
        Tasks.db(plugin, db, () -> store.top(game, 10), rows -> {
            if (rows == null || rows.isEmpty()) {
                Msg.info(to, "Nobody has won " + game.label + " yet.");
                return;
            }
            Msg.info(to, "Best at " + game.label + ":");
            int n = 0;
            for (ArenaStore.Stat s : rows) Msg.info(to, ++n + ". §f" + s.name() + " §7" + (game == GameKind.PARKOUR ? Match.seconds(s.best()) : s.won() + " won of " + s.played()));
        });
    }

    // ---- /duel

    /** The name to answer when it was left out: with one open challenge it is clear who is meant. */
    private String onlyChallenger(Player p) {
        List<String> asked = Bukkit.getOnlinePlayers().stream().filter(o -> duels.isOpen(p.getUniqueId(), o.getUniqueId())).map(o -> o.getName()).toList();
        return asked.size() == 1 ? asked.get(0) : "";
    }

    private void duel(Player p, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        boolean answer = args.length > 0 && (sub.equals("accept") || sub.equals("deny"));
        Player other = Bukkit.getPlayerExact(answer ? args.length == 2 ? args[1] : onlyChallenger(p) : args.length == 1 ? args[0] : "");
        if (other == null || other == p || !p.canSee(other)) {
            Msg.err(p, "Usage: /duel <online player>, or /duel accept|deny [player] to answer a challenge");
            return;
        }
        if (sub.equals("deny") && answer) {
            duels.decline(p.getUniqueId(), other.getUniqueId());
            Msg.ok(p, "Declined.");
            return;
        }
        String no = refusal(p);
        if (no != null) {
            Msg.err(p, no);
            return;
        }
        List<Arena> open = openFor(GameKind.DUEL).stream().filter(a -> !reserved.contains(a.id)).toList();
        if (open.isEmpty()) {
            Msg.err(p, "There is no open duel arena.");
            return;
        }
        String theirs = refusal(other);
        if (theirs != null) {
            Msg.err(p, other.getName() + " can't duel right now.");
            return;
        }
        if (!answer) {
            String refused = AskLimits.refusal(duels.offer(p.getUniqueId(), other.getUniqueId(), p.getUniqueId()), other.getName());
            if (refused != null) {
                Msg.err(p, refused);
                return;
            }
            Msg.ok(p, "Asked " + other.getName() + ". They have a minute to answer.");
            Msg.info(other, p.getName() + " challenges you to a duel. You fight with arena items and keep your own.");
            Clickable.answer(other, "/duel accept " + p.getName(), "/duel deny " + p.getName());
            return;
        }
        if (!duels.isOpen(p.getUniqueId(), other.getUniqueId())) {
            Msg.err(p, "You have no open challenge from " + other.getName() + ".");
            return;
        }
        Arena free = open.stream().filter(this::isFree).findFirst().orElse(null);
        if (free == null) {
            Msg.err(p, "Every duel arena is in use. Try again in a moment.");
            return;
        }
        duels.take(p.getUniqueId(), other.getUniqueId());
        play(free, List.of(other, p), null, null);
    }

    // ---- staff

    private void save(Arena a) {
        String data = a.write();
        boolean open = a.open;
        db.async(() -> store.save(a.id, open, data));
    }

    private void log(CommandSender by, String action, Arena a, String detail) {
        audit.record(by.getName(), "arena." + action, a.name, detail);
    }

    private void manage(CommandSender sender, String sub, String[] args) {
        String name = args.length > 1 ? args[1] : "";
        if (sub.equals("create") || sub.equals("build")) {
            GameKind game = GameKind.find(args.length > 2 ? args[2] : null);
            if (!(sender instanceof Player p)) Msg.err(sender, "Only players can do that: the arena is made where you are.");
            else if (!Names.isValid(name) || game == null) Msg.info(p, "Usage: /arena " + sub + " <name> <" + String.join("|", Arrays.stream(GameKind.values()).map(GameKind::id).toList()) + ">");
            else if (named(name) != null || GameKind.find(name) != null) Msg.err(p, "Pick another name: that one is taken or is the name of a game.");
            else if (ModeWorlds.reserved(p.getWorld().getName())) Msg.err(p, "Not in the hub, plot or island world.");
            else if (sub.equals("build")) build(p, p.getWorld(), p.getLocation().getBlockX(), p.getLocation().getBlockY() + 10, p.getLocation().getBlockZ(), name, game, () -> { });
            else make(p, p.getWorld(), name, game, a -> Msg.ok(p, "Made " + a.name + ". Next: " + String.join(", ", a.missing()) + ". Use /arena edit " + a.name + " <what>, then /arena open " + a.name + "."));
            return;
        }
        Arena a = named(name);
        if (a == null) {
            Msg.err(sender, "Usage: /arena " + sub + " <arena>" + (name.isEmpty() ? "" : ". There is no arena called " + name + "."));
            return;
        }
        switch (sub) {
            case "info" -> info(sender, a);
            case "stop" -> {
                Match m = matches.get(a.id);
                if (m == null) {
                    Msg.err(sender, "Nobody is playing there.");
                    return;
                }
                m.callOff("staff stopped it");
                log(sender, "stop", a, "");
                Msg.ok(sender, "Stopped the match. Everyone got their things back.");
            }
            case "open" -> {
                if (!a.missing().isEmpty()) {
                    Msg.err(sender, "Still missing: " + String.join(", ", a.missing()) + ".");
                    return;
                }
                a.open = true;
                save(a);
                log(sender, "open", a, "");
                Msg.ok(sender, a.name + " is open." + (on(a.game) ? "" : " " + a.game.label + " is switched off: /settings set " + a.game.settingKey() + " on"));
            }
            case "close" -> {
                a.open = false;
                save(a);
                log(sender, "close", a, "");
                Msg.ok(sender, a.name + " is closed. A match there now is played to its end.");
            }
            case "delete" -> {
                if (matches.containsKey(a.id) || working.contains(a.id)) {
                    Msg.err(sender, "It is in use. Stop the match first with /arena stop " + a.name + ".");
                    return;
                }
                if (!confirm.check(sender.getName(), "delete " + a.id)) {
                    Msg.info(sender, "This removes the arena " + a.name + " (its blocks stay). Type it again within 30 seconds to confirm.");
                    return;
                }
                for (UUID u : queue.clear(a.id)) tell(u, a.name + " was removed.");
                starting.remove(a.id);
                arenas.remove(a.id);
                db.async(() -> store.delete(a.id));
                log(sender, "delete", a, "");
                Msg.ok(sender, "Removed " + a.name + ". Its blocks and records stay.");
            }
            default -> {
                if (sender instanceof Player p) edit(p, a, args);
                else Msg.err(sender, "Only players can do that: it uses the place where you stand.");
            }
        }
    }

    private void make(CommandSender p, World world, String name, GameKind game, Consumer<Arena> then) {
        Tasks.db(plugin, db, () -> store.create(name, game, now()), a -> {
            if (a == null) {
                Msg.err(p, "That name is taken, or the database did not answer.");
                return;
            }
            a.world = world.getName();
            arenas.put(a.id, a);
            save(a);
            log(p, "create", a, game.label);
            then.accept(a);
        });
    }

    // ---- for the hub

    /** Players who wait for this game or play it, in all its arenas. */
    public int waiting(GameKind game) {
        return openFor(game).stream().mapToInt(a -> queue.size(a.id)).sum();
    }

    public int playing(GameKind game) {
        return matches.values().stream().filter(m -> m.arena.game == game).mapToInt(Match::playing).sum();
    }

    /** Games that are switched on, have no arena yet and can be built without a map of one's own. */
    public List<GameKind> buildable() {
        return Arrays.stream(GameKind.values()).filter(g -> Blueprint.has(g) && on(g) && arenas.values().stream().noneMatch(a -> a.game == g)).toList();
    }

    /** Builds a ready arena with its lowest layer at {@code y}. {@code then} runs when it is open; not when it was refused. */
    public void buildFor(CommandSender by, World world, int x, int y, int z, GameKind game, Runnable then) {
        String name = "hub_" + game.id();
        for (int n = 2; named(name) != null; n++) name = "hub_" + game.id() + n;
        build(by, world, x, y, z, name, game, then);
    }

    private void build(CommandSender p, World world, int middleX, int bottomY, int middleZ, String name, GameKind game, Runnable then) {
        if (!Blueprint.has(game)) {
            Msg.err(p, game.label + " needs a map of its own. Build it, then use /arena create " + name + " " + game.id() + ".");
            return;
        }
        Blueprint plan = new Blueprint(game, middleX, bottomY, middleZ);
        Region r = plan.region();
        if (r.y2() >= world.getMaxHeight()) {
            Msg.err(p, "There is not enough room above you. Go lower.");
            return;
        }
        for (Arena other : arenas.values()) {
            if (other.world.equals(world.getName()) && other.region() != null && other.region().overlaps(r)) {
                Msg.err(p, "That would touch the arena " + other.name + ". Go somewhere else.");
                return;
            }
        }
        for (int y = r.y1(); y <= r.y2(); y++) {
            for (int x = r.x1(); x <= r.x2(); x++) {
                for (int z = r.z1(); z <= r.z2(); z++) {
                    if (world.getBlockAt(x, y, z).getType().isAir()) continue;
                    Msg.err(p, "Something is in the way above you, at " + x + " " + y + " " + z + ". It needs " + r.sizeX() + "x" + r.sizeZ() + " blocks of air from 10 blocks above you.");
                    return;
                }
            }
        }
        make(p, world, name, game, a -> {
            plan.setUp(a, world.getName());
            working.add(a.id);
            save(a);
            Msg.info(p, "Building " + a.name + "...");
            blocks.box(world, r.x1(), r.y1(), r.z1(), r.x2(), r.y2(), r.z2(), (x, y, z) -> Material.valueOf(plan.at(x, y, z)), () -> {
                working.remove(a.id);
                if (arenas.get(a.id) != a) return;
                a.open = true;
                save(a);
                Msg.ok(p, a.name + " is ready and open. Join with /arena join " + a.name + ".");
                then.run();
            });
        });
    }

    private void info(CommandSender to, Arena a) {
        Region r = a.region();
        Msg.info(to, "§f" + a.name + " §7" + a.game.label + " in " + a.world + ": " + state(a));
        Msg.info(to, "Players " + a.min + " to " + a.max + ", time " + a.seconds + " seconds, spawns " + a.starts().size() + (a.goal > 0 ? ", points to win " + a.goal : "") + ", kit " + (a.kit.isEmpty() ? "built in" : "your own")
                + (r == null ? "" : ", box " + r.x1() + " " + r.y1() + " " + r.z1() + " to " + r.x2() + " " + r.y2() + " " + r.z2())
                + (a.game.falls() && r != null ? ", out below " + a.outHeight() : "") + (a.floor == null ? "" : ", floor " + a.floor.size() + " " + a.floor.material)
                + (a.game == GameKind.PARKOUR ? ", checkpoints " + a.checkpoints.size() : ""));
        if (!a.missing().isEmpty()) Msg.info(to, "Still missing: " + String.join(", ", a.missing()) + ".");
    }

    private void edit(Player p, Arena a, String[] args) {
        String what = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "";
        if (!EDITS.contains(what)) {
            Msg.info(p, "Usage: /arena edit " + a.name + " <" + String.join("|", EDITS) + ">");
            return;
        }
        if (matches.containsKey(a.id) || working.contains(a.id)) {
            Msg.err(p, "It is in use. Stop the match first with /arena stop " + a.name + ".");
            return;
        }
        if (!p.getWorld().getName().equals(a.world)) {
            if (a.region() != null || !a.starts().isEmpty()) {
                Msg.err(p, "That arena is in " + a.world + ".");
                return;
            }
            if (ModeWorlds.reserved(p.getWorld().getName())) {
                Msg.err(p, "Not in the hub, plot or island world.");
                return;
            }
            a.world = p.getWorld().getName();
        }
        Location at = p.getLocation();
        int[] here = {at.getBlockX(), at.getBlockY(), at.getBlockZ()};
        String said;
        switch (what) {
            case "pos1", "pos2" -> {
                if (what.equals("pos1")) a.cornerA = here;
                else a.cornerB = here;
                a.floor = null; // it was measured in the old box
                said = "Corner set where you stand." + (a.game.breaksFloor() ? " Set the floor again after this." : "");
            }
            case "selection" -> {
                if (!outside.hasSelections()) {
                    Msg.err(p, "That needs WorldEdit and the worldedit module: /settings set worldedit.enabled on.");
                    return;
                }
                Outside.Selection s = outside.selection(p);
                if (s == null) {
                    Msg.err(p, "Select two corners in this world with WorldEdit first.");
                    return;
                }
                a.cornerA = new int[] {s.low().getBlockX(), s.low().getBlockY(), s.low().getBlockZ()};
                a.cornerB = new int[] {s.high().getBlockX(), s.high().getBlockY(), s.high().getBlockZ()};
                a.floor = null; // it was measured in the old box
                said = "Both corners set from your selection." + (a.game.breaksFloor() ? " Set the floor again after this." : "");
            }
            case "spawn" -> {
                if (a.spawns.size() >= 64) {
                    Msg.err(p, "64 spawns are enough.");
                    return;
                }
                if (a.game.teams()) {
                    Msg.err(p, a.game.label + " has two teams. Use redspawn and bluespawn.");
                    return;
                }
                a.spawns.add(SavedLocation.of(at));
                said = "Spawn " + a.spawns.size() + " added.";
            }
            case "clearspawns" -> {
                a.spawns.clear();
                for (Side s : Side.values()) a.spawns(s).clear();
                said = "All spawns removed.";
            }
            case "redspawn", "bluespawn" -> {
                Side side = what.startsWith("red") ? Side.RED : Side.BLUE;
                if (!a.game.teams()) {
                    Msg.err(p, a.game.label + " has no teams. Use spawn.");
                    return;
                }
                if (a.spawns(side).size() >= 64) {
                    Msg.err(p, "64 spawns are enough.");
                    return;
                }
                a.spawns(side).add(SavedLocation.of(at));
                said = side.label + " spawn " + a.spawns(side).size() + " added.";
            }
            case "redflag", "blueflag" -> {
                if (a.game != GameKind.CTF) {
                    Msg.err(p, a.game.label + " has no flags.");
                    return;
                }
                a.flags[what.startsWith("red") ? 0 : 1] = here;
                said = (what.startsWith("red") ? "Red" : "Blue") + " flag set where you stand.";
            }
            case "watch" -> {
                a.watch = SavedLocation.of(at);
                said = "People who watch start here.";
            }
            case "out" -> {
                a.out = at.getY();
                said = "Whoever drops below here has fallen.";
            }
            case "floor" -> {
                said = floor(p, a);
                if (said == null) return;
            }
            case "checkpoint" -> {
                a.checkpoints.add(here);
                said = "Checkpoint " + a.checkpoints.size() + " added.";
            }
            case "clearcheckpoints" -> {
                a.checkpoints.clear();
                said = "All checkpoints removed.";
            }
            case "finish" -> {
                a.finish = here;
                said = "Finish set.";
            }
            case "kit" -> {
                try {
                    a.kit = KeptState.of(p).encode();
                } catch (IOException e) {
                    Msg.err(p, "Your items could not be read.");
                    return;
                }
                said = a.game.fights() ? "Players now fight with a copy of what you carry." : "Saved, but " + a.game.label + " uses no items.";
            }
            case "clearkit" -> {
                a.kit = "";
                said = "The built-in kit is used again.";
            }
            default -> {
                int n = args.length > 3 && args[3].matches("\\d{1,5}") ? Integer.parseInt(args[3]) : -1;
                boolean time = what.equals("time");
                if (what.equals("goal")) {
                    if (!a.game.respawns() || n < 1 || n > 1000) {
                        Msg.err(p, a.game.respawns() ? "Use a number from 1 to 1000." : a.game.label + " has no points.");
                        return;
                    }
                    a.goal = n;
                    said = "Saved: goal " + n + ".";
                    break;
                }
                int low = time ? 10 : what.equals("min") ? a.game.min : Math.max(a.min, a.game.min);
                int high = time ? 7200 : what.equals("min") ? a.max : a.game == GameKind.DUEL ? 2 : 100;
                if (n < low || n > high) {
                    Msg.err(p, "Use a number from " + low + " to " + high + (time ? " (seconds)." : "."));
                    return;
                }
                if (time) a.seconds = n;
                else if (what.equals("min")) a.min = n;
                else a.max = n;
                said = "Saved: " + what + " " + n + ".";
            }
        }
        if (a.open && !a.missing().isEmpty()) {
            a.open = false;
            said += " The arena is closed until this is done: " + String.join(", ", a.missing()) + ".";
        }
        save(a);
        log(p, "edit", a, what);
        Msg.ok(p, said);
    }

    /** Every block in the box like the one the player stands on becomes the breakable floor. */
    private String floor(Player p, Arena a) {
        Region r = a.region();
        if (!a.game.breaksFloor()) {
            Msg.err(p, a.game.label + " has no floor that breaks.");
            return null;
        }
        if (r == null || r.volume() > Arena.MAX_VOLUME) {
            Msg.err(p, "Set both corners first, at most " + Arena.MAX_VOLUME + " blocks apart in total.");
            return null;
        }
        Material m = p.getLocation().subtract(0, 0.5, 0).getBlock().getType();
        if (!m.isSolid() || !m.isOccluding()) {
            Msg.err(p, "Stand on a full block of the floor.");
            return null;
        }
        BitSet set = new BitSet();
        for (int y = r.y1(); y <= r.y2(); y++) {
            for (int z = r.z1(); z <= r.z2(); z++) {
                for (int x = r.x1(); x <= r.x2(); x++) if (p.getWorld().getBlockAt(x, y, z).getType() == m) set.set(r.index(x, y, z));
            }
        }
        a.floor = new Floor(m.name(), r, set);
        return "The floor is every " + RewardSpec.pretty(m.name()) + " in the box: " + set.cardinality() + " blocks. It is put back after each match.";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        Set<String> out = new LinkedHashSet<>();
        boolean staff = sender.hasPermission(ADMIN);
        List<String> games = Arrays.stream(GameKind.values()).map(GameKind::id).toList();
        List<String> names = arenas.values().stream().filter(a -> staff || a.open).map(a -> a.name).toList();
        if (command.getName().equals("duel")) {
            if (args.length == 1) out.addAll(List.of("accept", "deny"));
            if (sender instanceof Player p) out.addAll(Lookup.visibleTo(p));
            return Lookup.matching(out, args);
        }
        if (args.length == 1) {
            out.addAll(List.of("join", "leave", "watch", "list", "stats", "top", "help"));
            if (staff) out.addAll(List.of("build", "create", "edit", "open", "close", "info", "stop", "delete"));
        } else if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "join" -> {
                    out.addAll(names);
                    for (GameKind g : GameKind.values()) if (!openFor(g).isEmpty()) out.add(g.id());
                }
                case "top" -> out.addAll(games);
                case "watch" -> out.addAll(names);
                case "edit", "open", "close", "info", "stop", "delete" -> { if (staff) out.addAll(names); }
                default -> { }
            }
        } else if (args.length == 3 && staff) {
            if (args[0].equalsIgnoreCase("edit")) out.addAll(EDITS);
            else if (args[0].equalsIgnoreCase("create") || args[0].equalsIgnoreCase("build")) out.addAll(games);
        }
        return Lookup.matching(out, args);
    }
}
