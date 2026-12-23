package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.arena.PlayRewards;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.gameevent.EventRules;
import com.mcserver.discordbot.game.progress.RewardSpec;
import com.mcserver.discordbot.game.rank.Rank;
import com.mcserver.discordbot.game.rank.RankManager;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.Plugin;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Does the steps of rules, custom commands and menu items, one after the other. A step that fails stops the run, or is
 * tried again when the run has tries left; steps that were done are never repeated. Not a module: it does nothing by
 * itself. Main thread only.
 */
public final class ScriptRunner {

    /** Things started by a run, that start another run, and so on: this many deep, then it is a loop. */
    public static final int MAX_DEPTH = 4;
    public static final String STAFF = "minecord.automation.notify";
    private static final int MAX_ACTIVE = 1000;

    /** Posts on Discord. {@code done} gets null, or why it did not work, on any thread. */
    @FunctionalInterface
    public interface DiscordOut {
        void send(String text, boolean staff, Consumer<String> done);
    }

    public record Target(UUID id, String name) {
        static Target of(Player p) {
            return new Target(p.getUniqueId(), p.getName());
        }
    }

    /** @param error null when every step was done; {@code step} is where it stopped, from 1 */
    public record Outcome(int step, String error, boolean stopped) {
        public boolean ok() {
            return error == null;
        }
    }

    /**
     * @param owner    the module it belongs to
     * @param source   {@code rule:x}, {@code command:x} or {@code menu:x/5}
     * @param title    what a player sees a reward is for
     * @param single   it is about the one player in {@code audience}
     * @param audience who the steps for players are for
     * @param values   extra placeholders
     * @param depth    how many runs led to this one
     */
    public record Job(String owner, String source, String title, List<Step> steps, boolean single, List<Target> audience, Map<String, String> values,
                      int retries, long retryWait, int depth, Consumer<Outcome> done) { }

    private static final class Run {
        final Job job;
        final String key;
        final Set<UUID> doneFor = new HashSet<>();
        int index;
        int retriesLeft;
        boolean over;

        Run(Job job, String key) {
            this.job = job;
            this.key = key;
            this.retriesLeft = job.retries();
        }
    }

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final EconomyService economy;
    private final RankManager ranks;
    private final PlayRewards rewards;
    private final Predicate<String> running;
    private final CustomFile<Bundle> bundles;
    private final Set<Run> active = new LinkedHashSet<>();
    private BiFunction<Player, String, String> menus = (p, id) -> "menus are switched off";
    private volatile DiscordOut discord;
    private int depth;
    private long counter;

    public ScriptRunner(Plugin plugin, Database db, GameConfig config, SettingsService settings, EconomyService economy, RankManager ranks, PlayRewards rewards,
                        Predicate<String> running, CustomFile<Bundle> bundles) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.economy = economy;
        this.ranks = ranks;
        this.rewards = rewards;
        this.running = running;
        this.bundles = bundles;
    }

    /** Opens a menu for a player; answers why not, or null. */
    void menus(BiFunction<Player, String, String> open) {
        this.menus = open;
    }

    /** Set by the Discord side; null while the bot does not run. */
    public void discord(DiscordOut out) {
        this.discord = out;
    }

    /** How deep the run is that is doing a step right now; 0 outside one. */
    int depth() {
        return depth;
    }

    boolean running(String module) {
        return running.test(module);
    }

    // ---- what is known about a player

    public ZoneId zone() {
        return EventRules.zone(settings.get("automation.timezone"));
    }

    private String rank(Player p) {
        return ranks.rankOf(p).map(Rank::id).orElse("");
    }

    private static long playtime(Player p) {
        return p.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20L; // counted in ticks, whatever its name says
    }

    Map<String, String> general() {
        LocalDateTime now = LocalDateTime.now(zone());
        Map<String, String> v = new HashMap<>();
        v.put("online", String.valueOf(Bukkit.getOnlinePlayers().size()));
        v.put("max", String.valueOf(Bukkit.getMaxPlayers()));
        v.put("time", now.format(DateTimeFormatter.ofPattern("HH:mm")));
        v.put("date", now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")));
        return v;
    }

    /** Everything a text about this player can use; {@code extra} wins. */
    Map<String, String> values(Player p, Map<String, String> extra) {
        Map<String, String> v = general();
        if (p != null) {
            Long balance = running("economy") ? economy.balanceIfAvailable(p.getUniqueId()) : null;
            v.put("player", p.getName());
            v.put("uuid", p.getUniqueId().toString());
            v.put("world", p.getWorld().getName());
            v.put("level", String.valueOf(p.getLevel()));
            v.put("balance", balance == null ? "" : Money.format(balance, config.currencySymbol()));
            v.put("rank", rank(p));
            v.put("playtime", Durations.format(playtime(p)));
        }
        v.putAll(extra);
        return v;
    }

    /** @param p null when only the conditions about the server are asked */
    Condition.Facts facts(Player p, ZoneId zone) {
        return new Condition.Facts() {
            @Override public boolean permission(String node) { return p.hasPermission(node); }
            @Override public String world() { return p.getWorld().getName(); }
            @Override public String rank() { return ScriptRunner.this.rank(p); }
            @Override public String gamemode() { return p.getGameMode().name(); }
            @Override public long level() { return p.getLevel(); }
            @Override public long playtime() { return ScriptRunner.playtime(p); }
            @Override public long balance() {
                Long b = ScriptRunner.this.running("economy") ? economy.balanceIfAvailable(p.getUniqueId()) : null;
                return b == null ? -1 : b;
            }
            @Override public long online() { return Bukkit.getOnlinePlayers().size(); }
            @Override public LocalDateTime now() { return LocalDateTime.now(zone); }
            @Override public int roll() { return ThreadLocalRandom.current().nextInt(100); }
            @Override public boolean module(String id) { return ScriptRunner.this.running(id); }
        };
    }

    // ---- running

    void start(Job job) {
        Run r = new Run(job, "auto:" + job.source() + ":" + System.currentTimeMillis() + ":" + ++counter);
        if (active.size() >= MAX_ACTIVE) {
            job.done().accept(new Outcome(1, "too many things are waiting at the same time", false));
            return;
        }
        active.add(r);
        go(r, false);
    }

    /** Ends what is waiting. {@code source} null = everything of the module. */
    void stop(String owner, String source, String why) {
        for (Run r : List.copyOf(active)) {
            if (r.job.owner().equals(owner) && (source == null || r.job.source().equals(source))) end(r, why, true);
        }
    }

    private void end(Run r, String error, boolean stopped) {
        if (r.over) return;
        r.over = true;
        active.remove(r);
        r.job.done().accept(new Outcome(r.index + 1, error, stopped));
    }

    private void later(Run r, long seconds) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> go(r, true), Math.max(1, seconds * 20));
    }

    private void failed(Run r, String error) {
        if (r.over) return;
        if (r.retriesLeft > 0) {
            r.retriesLeft--;
            later(r, r.job.retryWait());
        } else {
            end(r, error, false);
        }
    }

    private void next(Run r) {
        r.index++;
        r.doneFor.clear();
    }

    /** @param ownTick whether this is a tick task of its own, and so surely not inside a command that is being done */
    private void go(Run r, boolean ownTick) {
        while (!r.over) {
            if (r.index >= r.job.steps().size()) {
                end(r, null, false);
                return;
            }
            Step s = r.job.steps().get(r.index);
            // From Minecraft 1.20.3 on, a command that is started inside another one waits until that one is over. Then
            // nobody knows any more what led to it, and the loop guard would not work.
            if (!ownTick && (s.kind() == Step.Kind.COMMAND || s.kind() == Step.Kind.CONSOLE)) {
                later(r, 0);
                return;
            }
            switch (s.kind()) {
                case WAIT -> {
                    next(r);
                    later(r, s.seconds());
                    return;
                }
                case REWARD, BUNDLE -> {
                    reward(r, s);
                    return;
                }
                case DISCORD, ALERT -> {
                    DiscordOut out = discord;
                    if (out == null) {
                        failed(r, "the Discord bot is not running");
                        return;
                    }
                    out.send(Template.discord(s.text(), first(r)), s.kind() == Step.Kind.ALERT, error -> Tasks.sync(plugin, () -> after(r, error)));
                    return;
                }
                default -> {
                    String error = perform(r, s);
                    if (r.over) return;
                    if (error != null) {
                        failed(r, error);
                        return;
                    }
                    next(r);
                }
            }
        }
    }

    private void after(Run r, String error) {
        if (r.over) return;
        if (error != null) {
            failed(r, error);
            return;
        }
        next(r);
        go(r, false);
    }

    /** The values for a step that is done once. */
    private Map<String, String> first(Run r) {
        Player p = r.job.single() ? Bukkit.getPlayer(r.job.audience().get(0).id()) : null;
        return values(p, r.job.values());
    }

    private String perform(Run r, Step s) {
        if (!s.perPlayer()) return once(r, s, first(r));
        String error = null;
        for (Target t : r.job.audience()) {
            if (r.doneFor.contains(t.id())) continue;
            Player p = Bukkit.getPlayer(t.id());
            if (p == null && s.kind().player) {
                if (!r.job.single()) continue;
                end(r, t.name() + " left the server", true);
                return null;
            }
            Map<String, String> v = values(p, r.job.values());
            v.putIfAbsent("player", t.name());
            v.putIfAbsent("uuid", t.id().toString());
            String no = s.kind().player ? toPlayer(r, s, p, v) : once(r, s, v);
            if (no == null) r.doneFor.add(t.id());
            else error = no;
        }
        return error;
    }

    private String once(Run r, Step s, Map<String, String> v) {
        switch (s.kind()) {
            case BROADCAST -> {
                String text = Template.chat(s.text(), v);
                for (Player p : Bukkit.getOnlinePlayers()) Msg.raw(p, text);
                return null;
            }
            case STAFF -> {
                staff(Template.chat(s.text(), v));
                return null;
            }
            case CONSOLE -> {
                return console(r, s.text(), v);
            }
            default -> throw new IllegalStateException(s.kind().name());
        }
    }

    static void staff(String text) {
        for (Player p : Bukkit.getOnlinePlayers()) if (p.hasPermission(STAFF)) Msg.info(p, text);
    }

    private String toPlayer(Run r, Step s, Player p, Map<String, String> v) {
        LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();
        switch (s.kind()) {
            case MESSAGE -> Msg.raw(p, Template.chat(s.text(), v));
            case ACTIONBAR -> p.sendActionBar(legacy.deserialize(Template.chat(s.text(), v)));
            case TITLE -> {
                String[] parts = s.text().split("\\|", 2);
                p.showTitle(Title.title(legacy.deserialize(Template.chat(parts[0].strip(), v)), legacy.deserialize(parts.length > 1 ? Template.chat(parts[1].strip(), v) : "")));
            }
            case SOUND -> p.playSound(p.getLocation(), s.text(), 1f, 1f);
            case MENU -> {
                return menus.apply(p, s.text());
            }
            case COMMAND -> {
                return asPlayer(r, p, Template.command(s.text(), v));
            }
            default -> throw new IllegalStateException(s.kind().name());
        }
        return null;
    }

    /** Like typing it: the same permissions, and everything that can stop a command (mutes, matches, fights) still can. */
    @SuppressWarnings("deprecation") // the event is made here on purpose, so other plugins and modules see the command
    private String asPlayer(Run r, Player p, String line) {
        int before = depth;
        depth = r.job.depth() + 1;
        try {
            PlayerCommandPreprocessEvent e = new PlayerCommandPreprocessEvent(p, "/" + line);
            Bukkit.getPluginManager().callEvent(e);
            if (e.isCancelled() || !e.getMessage().startsWith("/")) return null; // they were told why
            Command known = Bukkit.getCommandMap().getCommand(word(e.getMessage().substring(1)));
            if (known != null && !known.testPermissionSilent(p)) { // newer versions act as if it did not exist
                Msg.err(p, "You don't have permission to use /" + word(line) + ".");
                return null;
            }
            return Bukkit.dispatchCommand(p, e.getMessage().substring(1)) ? null : "/" + word(line) + " is not a command";
        } catch (RuntimeException ex) {
            plugin.getLogger().warning(r.job.source() + ": /" + line + " failed: " + ex);
            return "/" + word(line) + " failed (see the server log)";
        } finally {
            depth = before;
        }
    }

    private static String word(String line) {
        return line.split("\\s+", 2)[0];
    }

    private String console(Run r, String text, Map<String, String> v) {
        String key = r.job.owner() + ".console";
        if (!settings.getBoolean(key)) return "console commands are switched off (/settings set " + key + " on)";
        String line;
        try {
            line = Template.console(text, v);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        Command known = Bukkit.getCommandMap().getCommand(word(line));
        List<String> names = new ArrayList<>(List.of(word(line)));
        if (known != null) {
            names.add(known.getName());
            names.addAll(known.getAliases());
        }
        if (blocked(settings.get("automation.console-blocked"), names)) return "/" + word(line) + " may not be run from here (automation.console-blocked)";
        int before = depth;
        depth = r.job.depth() + 1;
        try {
            return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line) ? null : "/" + word(line) + " is not a command";
        } catch (RuntimeException ex) {
            plugin.getLogger().warning(r.job.source() + ": console command " + line + " failed: " + ex);
            return "/" + word(line) + " failed (see the server log)";
        } finally {
            depth = before;
        }
    }

    /** Whether one of a command's names is on the list, with or without {@code plugin:} in front. Pure. */
    static boolean blocked(String list, List<String> names) {
        Set<String> no = new HashSet<>(Arrays.stream(list.toLowerCase(Locale.ROOT).split(",")).map(String::strip).toList());
        for (String n : names) {
            String name = n.toLowerCase(Locale.ROOT);
            if (no.contains(name) || no.contains(name.substring(name.indexOf(':') + 1))) return true;
        }
        return false;
    }

    private void reward(Run r, Step s) {
        List<RewardSpec> give;
        String why = r.job.title();
        if (s.kind() == Step.Kind.BUNDLE) {
            if (!running("bundles")) {
                failed(r, "reward bundles are switched off");
                return;
            }
            Bundle b = bundles.get(s.text());
            if (b == null || b.rewards().isEmpty()) {
                failed(r, b == null ? "there is no bundle called " + s.text() : "the bundle " + s.text() + " is empty");
                return;
            }
            give = b.rewards();
            why = Template.colours(b.name());
        } else {
            give = List.of(s.reward());
        }
        pay(r.job.audience(), give, r.key, "step " + (r.index + 1), why, error -> after(r, error));
    }

    /** Pays rewards once per key and label. {@code done} gets null when everyone has everything, on the main thread. */
    void pay(List<Target> to, List<RewardSpec> give, String key, String label, String why, Consumer<String> done) {
        for (RewardSpec g : give) {
            if (g.type() == RewardSpec.Type.MONEY && !running("economy")) {
                done.accept("the economy is switched off, so money can't be given");
                return;
            }
            if (g.type() == RewardSpec.Type.XP && !running("seasons")) {
                done.accept("seasons are switched off, so season XP can't be given");
                return;
            }
        }
        Tasks.db(plugin, db, () -> {
            int missing = 0;
            for (Target t : to) {
                if (!rewards.pay(t.id(), give, key, label, why).isEmpty()) economy.refreshNow(t.id());
                if (rewards.count(t.id(), key, label) < give.size()) missing++;
            }
            return missing;
        }, missing -> done.accept(missing == null ? "the database did not answer" : missing > 0 ? "a reward could not be paid to " + missing + (missing == 1 ? " player" : " players") : null));
    }

    /** What the steps would do, in words, without doing it. */
    List<String> preview(String owner, List<Step> steps, boolean single, List<Target> audience, Map<String, String> values) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            Step s = steps.get(i);
            Player p = audience.isEmpty() ? null : Bukkit.getPlayer(audience.get(0).id());
            Map<String, String> v = values(single || s.perPlayer() ? p : null, values);
            String what = switch (s.kind()) {
                case DISCORD, ALERT -> Template.discord(s.text(), v) + (discord == null ? " §c(the bot is not running)" : "");
                case COMMAND -> "/" + Template.command(s.text(), v);
                case CONSOLE -> {
                    try {
                        yield "/" + Template.console(s.text(), v) + (settings.getBoolean(owner + ".console") ? "" : " §c(switched off: /settings set " + owner + ".console on)");
                    } catch (IllegalArgumentException e) {
                        yield "§c" + e.getMessage();
                    }
                }
                case REWARD -> s.reward().describe(config.currencySymbol());
                case BUNDLE -> {
                    Bundle b = bundles.get(s.text());
                    yield b == null ? "§cthere is no bundle called " + s.text() : describe(b);
                }
                case WAIT, SOUND, MENU -> s.text();
                default -> Template.chat(s.text(), v);
            };
            out.add((i + 1) + ". " + s.kind().id() + (!single && s.perPlayer() ? " (for " + audience.size() + " online)" : "") + ": §f" + what);
        }
        return out;
    }

    String describe(Bundle b) {
        return Template.colours(b.name()) + "§f: " + String.join(", ", b.rewards().stream().map(x -> x.describe(config.currencySymbol())).toList());
    }
}
