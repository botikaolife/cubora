package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.arena.GameKind;
import com.mcserver.discordbot.game.arena.Match;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.custom.AutoStore.State;
import com.mcserver.discordbot.game.custom.ScriptRunner.Job;
import com.mcserver.discordbot.game.custom.ScriptRunner.Outcome;
import com.mcserver.discordbot.game.custom.ScriptRunner.Target;
import com.mcserver.discordbot.game.custom.Trigger.Kind;
import com.mcserver.discordbot.game.gameevent.EventRules;
import com.mcserver.discordbot.game.gameevent.GameEvent;
import com.mcserver.discordbot.game.login.LoggedInEvent;
import com.mcserver.discordbot.game.login.LoginModule;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLevelChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * The {@code automation} module: rules from {@code custom/automations.yml} that start when something happens or at a
 * time. It decides whether a rule runs (pause, limits, conditions, one turn per player) and keeps the history;
 * {@link ScriptRunner} does the steps. Main thread only, except where a method says otherwise.
 */
public final class AutomationModule implements Listener {

    static final String ID = "automation";
    private static final String ALIVE = "alive";
    private static final long DAY = 86_400;

    /** What a failed rule looks like to whoever wants to know (the Discord side). */
    public record Alert(String rule, String text) { }

    private static final class Live {
        final Deque<Long> starts = new ArrayDeque<>();
        String skipped = "";
        long limitedAt;
        long alertedAt;
    }

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final AutoStore store;
    private final CustomFile<Rule> rules;
    private final ScriptRunner runner;
    private final AuditLog audit;
    /** Players in an arena match, whose deaths and trips do not count. */
    private final Predicate<Player> busy;
    private final Map<String, State> states = new HashMap<>();
    private final Map<String, Live> live = new HashMap<>();
    private final Map<UUID, String> ranks = new HashMap<>();
    /** Rule and player pairs that had their only turn, so a playtime rule does not ask the database every time. */
    private final Set<String> hadTurn = new HashSet<>();
    private volatile Consumer<Alert> alerts = a -> { };
    private BukkitTask timer;
    private long seconds;

    public AutomationModule(Plugin plugin, Database db, SettingsService settings, AutoStore store, CustomFile<Rule> rules, ScriptRunner runner, AuditLog audit,
                            Predicate<Player> busy) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.rules = rules;
        this.runner = runner;
        this.audit = audit;
        this.busy = busy;
    }

    static long now() {
        return Instant.now().getEpochSecond();
    }

    public void start() {
        rules.reload();
        states.clear();
        states.putAll(store.states());
        live.clear();
        hadTurn.clear();
        ranks.clear();
        for (Player p : Bukkit.getOnlinePlayers()) loadRank(p);
        long now = now();
        String alive = store.value(ALIVE);
        store.value(ALIVE, String.valueOf(now));
        db.async(() -> store.prune(now - settings.getInt("automation.history-days") * DAY));
        seconds = 0;
        boolean starting = Bukkit.getCurrentTick() < 20 && Bukkit.getOnlinePlayers().isEmpty();
        timer = Bukkit.getScheduler().runTaskTimer(plugin, this::second, 20, 20);
        if (!starting) return;
        // The first tick comes when the server is done starting.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (timer == null) return;
            if (alive.matches("\\d+")) fire(Kind.SERVER_CRASH, null, Map.of("downtime", Durations.format(now - Long.parseLong(alive))), t -> true);
            fire(Kind.SERVER_START, null, Map.of(), t -> true);
        });
    }

    public void stop() {
        if (timer != null) timer.cancel();
        timer = null;
        runner.stop(ID, null, "the server or the module was stopped");
        db.async(() -> store.value(ALIVE, "")); // a proper end; without it the next start knows about a crash
    }

    boolean on() {
        return timer != null;
    }

    /** Reads the file again. */
    public boolean reload() {
        hadTurn.clear();
        return rules.reload();
    }

    public void alerts(Consumer<Alert> to) {
        this.alerts = to;
    }

    public AutoStore store() {
        return store;
    }

    public CustomFile<Rule> rules() {
        return rules;
    }

    // ---- state

    State state(String rule) {
        return states.getOrDefault(rule, State.NEW);
    }

    private void save(String rule, State s) {
        states.put(rule, s);
        db.async(() -> store.save(rule, s));
    }

    String skipped(String rule) {
        Live l = live.get(rule);
        return l == null ? "" : l.skipped;
    }

    /** Why a rule does not run now: switched off in the file, or paused. Empty when it does. */
    public String paused(Rule r) {
        return !r.enabled() ? "switched off in the file" : state(r.id()).paused();
    }

    public void pause(String rule, String why) {
        State s = state(rule);
        save(rule, new State(why, s.spec(), 0, s.lastAt(), s.fails()));
        runner.stop(ID, "rule:" + rule, "the rule was paused");
    }

    /** Ends a pause. A schedule goes on from now; times in between are not made up for. */
    public void resume(String rule) {
        save(rule, new State("", "", 0, state(rule).lastAt(), 0));
    }

    void forget(String rule) {
        runner.stop(ID, "rule:" + rule, "the rule was deleted");
        states.remove(rule);
        live.remove(rule);
        hadTurn.clear();
        db.async(() -> store.forget("rule:" + rule));
    }

    /** Lets a player, or everyone when null, have their turn again. */
    void again(String rule, UUID player, Consumer<Integer> then) {
        hadTurn.clear();
        Tasks.db(plugin, db, () -> store.release("rule:" + rule, player == null ? null : player.toString()), n -> then.accept(n == null ? 0 : n));
    }

    ZoneId zone(Rule r) {
        return r.zone() != null ? r.zone() : runner.zone();
    }

    /** When a scheduled rule runs next; 0 when it is not known or never. */
    public long nextAt(Rule r) {
        return paused(r).isEmpty() && settings.getBoolean("automation.schedules") ? Math.max(0, state(r.id()).nextAt()) : 0;
    }

    // ---- the clock

    private void second() {
        long now = now();
        if (settings.getBoolean("automation.schedules")) for (Rule r : List.copyOf(rules.all().values())) if (r.trigger().kind() == Kind.SCHEDULE) schedule(r, now);
        seconds++;
        if (seconds % 5 == 0 && uses(Kind.RANK_CHANGE)) for (Player p : Bukkit.getOnlinePlayers()) rank(p);
        if (seconds % 15 == 0 && uses(Kind.PLAYTIME)) for (Player p : Bukkit.getOnlinePlayers()) playtime(p);
        if (seconds % 60 == 0) db.async(() -> store.value(ALIVE, String.valueOf(now)));
        if (seconds % DAY == 0) db.async(() -> store.prune(now - settings.getInt("automation.history-days") * DAY));
    }

    private boolean uses(Kind kind) {
        for (Rule r : rules.all().values()) if (r.trigger().kind() == kind) return true;
        return false;
    }

    private void schedule(Rule r, long now) {
        if (!paused(r).isEmpty()) return;
        State s = state(r.id());
        String spec = r.trigger().raw() + " " + zone(r);
        if (!spec.equals(s.spec())) { // new, changed or resumed
            save(r.id(), new State("", spec, r.trigger().schedule().next(0, now, zone(r)), s.lastAt(), s.fails()));
            return;
        }
        if (s.nextAt() <= 0 || now < s.nextAt()) return;
        long due = s.nextAt();
        // Written before it runs: after a crash it is skipped, never done twice.
        save(r.id(), new State("", spec, r.trigger().schedule().next(due, now, zone(r)), s.lastAt(), s.fails()));
        if (now - due > EventRules.LATE_SECONDS && !r.runMissed()) {
            log(r, r.trigger().raw(), "", "MISSED", "the server was not running at " + EventRules.show(due, zone(r)));
            return;
        }
        launch(r, r.trigger().raw(), null, Map.of(), 0, false);
    }

    // ---- what starts rules

    private void fire(Kind kind, Player p, Map<String, String> extra, Predicate<Trigger> fits) {
        if (!on()) return;
        for (Rule r : List.copyOf(rules.all().values())) {
            if (r.trigger().kind() == kind && fits.test(r.trigger())) launch(r, r.trigger().raw(), p, extra, runner.depth(), false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        loadRank(p);
        if (!LoginModule.waiting(p)) arrived(p);
    }

    /** With password login, arriving is having logged in. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onLoggedIn(LoggedInEvent e) {
        arrived(e.getPlayer());
    }

    private void arrived(Player p) {
        boolean first = !p.hasPlayedBefore();
        // One tick later the player really is in the world, and can get titles and menus.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            if (first) fire(Kind.FIRST_JOIN, p, Map.of(), t -> true);
            fire(Kind.JOIN, p, Map.of(), t -> true);
            int online = Bukkit.getOnlinePlayers().size();
            fire(Kind.PLAYERS, null, Map.of(), t -> t.number() == online);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        ranks.remove(e.getPlayer().getUniqueId());
        fire(Kind.QUIT, e.getPlayer(), Map.of(), t -> true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (busy.test(p)) return;
        Player killer = p.getKiller();
        fire(Kind.DEATH, p, Map.of("killer", killer == null ? "" : killer.getName()), t -> true);
        if (killer != null && killer != p) fire(Kind.KILL, killer, Map.of("victim", p.getName()), t -> true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLevel(PlayerLevelChangeEvent e) {
        if (!busy.test(e.getPlayer())) fire(Kind.LEVEL, e.getPlayer(), Map.of(), t -> e.getOldLevel() < t.number() && e.getNewLevel() >= t.number());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        if (!busy.test(e.getPlayer())) fire(Kind.WORLD, e.getPlayer(), Map.of("from", e.getFrom().getName()), t -> t.about(e.getPlayer().getWorld().getName()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        String text = PlainTextComponentSerializer.plainText().serialize(e.message());
        Tasks.sync(plugin, () -> {
            if (e.getPlayer().isOnline()) fire(Kind.CHAT, e.getPlayer(), Map.of("message", text), t -> says(text, t.text()));
        });
    }

    /** Whether a chat line has these words in it, as whole words and in any case. Pure. */
    static boolean says(String line, String words) {
        return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(words) + "(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(line).find();
    }

    private void playtime(Player p) {
        long played = p.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20L;
        fire(Kind.PLAYTIME, p, Map.of(), t -> played >= t.number());
    }

    private void loadRank(Player p) {
        UUID id = p.getUniqueId();
        Tasks.db(plugin, db, () -> {
            String r = store.rank(id);
            return r == null ? "?" : r;
        }, r -> {
            if (r != null && p.isOnline()) ranks.put(id, r);
        });
    }

    private void rank(Player p) {
        UUID id = p.getUniqueId();
        String before = ranks.get(id);
        String is = runner.values(p, Map.of()).get("rank");
        if (before == null || before.equals(is)) return;
        ranks.put(id, is);
        db.async(() -> store.rank(id, is));
        // Never looked at before: that is where the player starts, not a change.
        if (!before.equals("?")) fire(Kind.RANK_CHANGE, p, Map.of("old_rank", before), t -> t.about(is));
    }

    /** A player sent a report. */
    public void reported(Player by, String target, String reason) {
        fire(Kind.REPORT, by, Map.of("target", target, "reason", reason), t -> true);
    }

    /** Any thread. */
    public void achieved(UUID player, String id, String name) {
        online(player, p -> fire(Kind.ACHIEVEMENT, p, Map.of("achievement", name), t -> t.about(id) || t.about(name)));
    }

    /** A Discord account was linked to this player. Any thread. */
    public void linked(UUID player) {
        online(player, p -> fire(Kind.LINK, p, Map.of(), t -> true));
    }

    private void online(UUID player, Consumer<Player> then) {
        Tasks.sync(plugin, () -> {
            Player p = Bukkit.getPlayer(player);
            if (p != null) then.accept(p);
        });
    }

    public void eventStarted(GameEvent e) {
        fire(Kind.EVENT_START, null, Map.of("event", e.title, "type", e.type.id()), t -> t.about(e.type.id()));
    }

    public void eventEnded(GameEvent e) {
        fire(Kind.EVENT_END, null, Map.of("event", e.title, "type", e.type.id(), "result", e.result), t -> t.about(e.type.id()));
    }

    public void matchPlayed(Match.Result r) {
        if (!r.decided()) return;
        GameKind game = r.arena().game;
        for (UUID u : r.standing().winners()) {
            online(u, p -> fire(Kind.MATCH_WIN, p, Map.of("game", game.name().toLowerCase(Locale.ROOT)), t -> t.about(game.name()) || t.about(game.label)));
        }
    }

    // ---- running a rule

    private Live live(String rule) {
        return live.computeIfAbsent(rule, k -> new Live());
    }

    /** Who the steps for players are for: the player, or everyone online who fits the conditions about players. */
    private List<Target> audience(Rule r, Player p) {
        if (p != null) return List.of(Target.of(p));
        List<Target> out = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) if (Condition.unmet(r.conditions(), runner.facts(o, zone(r)), true) == null) out.add(Target.of(o));
        return out;
    }

    /** @param staff someone asked for it: a pause, limits and turns do not count, conditions do */
    private void launch(Rule r, String cause, Player p, Map<String, String> extra, int depth, boolean staff) {
        if (!staff && !paused(r).isEmpty()) return;
        String turn = r.id() + " " + (p == null ? "" : p.getUniqueId());
        if (!staff && r.once() && hadTurn.contains(turn)) return;
        Live l = live(r.id());
        Condition no = Condition.unmet(r.conditions(), runner.facts(p, zone(r)), p == null ? false : null);
        if (no != null) {
            l.skipped = (p == null ? "" : p.getName() + ": ") + "\"" + no.raw() + "\" was not true";
            return;
        }
        if (depth >= ScriptRunner.MAX_DEPTH) {
            limited(r, l, cause, "rules started each other in a loop, so this one was stopped", 60);
            return;
        }
        long now = now();
        if (!staff) {
            String limit = limit(l.starts, now, (int) settings.getInt("automation.runs-per-minute"), r.perHour());
            if (limit != null) {
                limited(r, l, cause, limit, limit.contains("hour") ? 3600 : 60);
                return;
            }
        }
        l.starts.addLast(now);
        // Taken now: a player who leaves is gone when the steps run.
        Map<String, String> values = p == null ? extra : runner.values(p, extra);
        List<Target> audience = audience(r, p);
        String who = p == null ? "" : p.getUniqueId().toString();
        boolean turns = !staff && (r.once() || r.cooldown() > 0);
        Job job = new Job(ID, "rule:" + r.id(), "Reward", r.steps(), p != null, audience, values, r.retries(), r.retryWait(), depth,
                o -> done(r, cause, p == null ? "" : p.getName(), o, turns ? who : null));
        if (!turns) {
            // Next tick, never in the middle of a death or a quit.
            Tasks.sync(plugin, () -> {
                if (on()) runner.start(job);
            });
            return;
        }
        Tasks.db(plugin, db, () -> store.claim("rule:" + r.id(), who, r.cooldown(), r.once(), now), left -> {
            if (left == null || !on()) return;
            if (r.once()) hadTurn.add(turn);
            if (left == 0) runner.start(job);
            else l.skipped = (p == null ? "" : p.getName() + ": ") + (left < 0 ? "had it already" : "has to wait " + Durations.format(left));
        });
    }

    /** Why a rule may not start again yet, or null. Pure; forgets starts that are over an hour old. */
    static String limit(Deque<Long> starts, long now, int perMinute, int perHour) {
        while (!starts.isEmpty() && starts.peekFirst() <= now - 3600) starts.removeFirst();
        if (perHour > 0 && starts.size() >= perHour) return "it already ran " + perHour + " times in an hour";
        int recent = 0;
        for (long at : starts) if (at > now - 60) recent++;
        return recent >= perMinute ? "it already ran " + perMinute + " times in a minute" : null;
    }

    private void limited(Rule r, Live l, String cause, String why, long quiet) {
        l.skipped = why;
        long now = now();
        if (now - l.limitedAt < quiet) return; // one line, not one for every time
        l.limitedAt = now;
        log(r, cause, "", "LIMITED", why);
        alert(r, "was held back: " + why);
    }

    private void log(Rule r, String cause, String player, String result, String detail) {
        long now = now();
        db.async(() -> store.log("rule:" + r.id(), cause, player, result, detail, now));
    }

    private void done(Rule r, String cause, String player, Outcome o, String turnOf) {
        int all = r.steps().size();
        log(r, cause, player, o.ok() ? "DONE" : o.stopped() ? "STOPPED" : "FAILED",
                o.ok() ? all + (all == 1 ? " step" : " steps") : "step " + Math.min(o.step(), all) + " of " + all + ": " + o.error());
        State s = state(r.id());
        if (!o.ok() && o.step() <= 1 && turnOf != null) { // nothing was done, so nobody lost their turn
            hadTurn.remove(r.id() + " " + turnOf);
            db.async(() -> store.release("rule:" + r.id(), turnOf));
        }
        if (o.stopped() || rules.get(r.id()) == null) return;
        int fails = o.ok() ? 0 : s.fails() + 1;
        long most = settings.getInt("automation.pause-after-failures");
        boolean pause = !o.ok() && most > 0 && fails >= most;
        String paused = pause ? "it failed " + fails + " times in a row" : s.paused();
        save(r.id(), new State(paused, s.spec(), s.nextAt(), now(), fails));
        if (o.ok()) return;
        if (pause) {
            audit.record("automation", "automation.pause", r.id(), paused);
            live(r.id()).alertedAt = 0;
        }
        alert(r, "failed at step " + o.step() + ": " + o.error() + (pause ? ". It is paused now, because " + paused + ". /automation resume " + r.id() + " starts it again" : ""));
    }

    /** Tells staff in the game and on Discord, at most every ten minutes for one rule. */
    private void alert(Rule r, String text) {
        Live l = live(r.id());
        if (!settings.getBoolean("automation.notify-failures") || now() - l.alertedAt < 600) return;
        l.alertedAt = now();
        plugin.getLogger().warning("Automation " + r.id() + " " + text);
        ScriptRunner.staff("§eAutomation §f" + r.id() + " §e" + text + ".");
        alerts.accept(new Alert(r.id(), text));
    }

    /** Runs a rule for staff. Answers why it can't, or null. */
    public String runNow(Rule r, Player p, String by) {
        if (r.steps().isEmpty()) return "it has no steps yet";
        if (r.trigger().kind().player && p == null) return "it is about a player, so name one who is online";
        Player about = r.trigger().kind().player ? p : null;
        Condition no = Condition.unmet(r.conditions(), runner.facts(about, zone(r)), about == null ? false : null);
        if (no != null) return "\"" + no.raw() + "\" is not true right now";
        launch(r, "started by " + by, about, examples(r.trigger().kind()), 0, true);
        return null;
    }

    /** Stand-ins for what only the real thing knows. */
    static Map<String, String> examples(Kind kind) {
        Map<String, String> out = new HashMap<>();
        for (String v : kind.values) out.put(v, v.equals("downtime") ? "5m" : "example_" + v);
        return out;
    }

    /** What would happen for this player right now, without doing it. */
    List<String> test(Rule r, Player p) {
        List<String> out = new ArrayList<>();
        Player about = r.trigger().kind().player ? p : null;
        out.add("When: §f" + r.trigger().raw() + (paused(r).isEmpty() ? "" : " §e(paused)"));
        if (r.trigger().kind().player && p == null) {
            out.add("§cIt is about a player, so name one who is online.");
            return out;
        }
        for (Condition c : r.conditions()) {
            boolean ok;
            if (c.kind().player && about == null) {
                out.add("If: §f" + c.raw() + " §7(chooses who the steps for players are for)");
                continue;
            }
            if (c.kind() == Condition.Kind.CHANCE) {
                out.add("If: §f" + c.raw() + " §7(by chance)");
                continue;
            }
            ok = c.test(runner.facts(about, zone(r)));
            out.add("If: §f" + c.raw() + (ok ? " §ayes" : " §cno, so it would stop here"));
        }
        if (r.steps().isEmpty()) out.add("§cIt has no steps yet.");
        for (String line : runner.preview(ID, r.steps(), about != null, audience(r, about), examples(r.trigger().kind()))) out.add(line);
        return out;
    }
}
