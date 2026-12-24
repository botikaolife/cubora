package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.ops.OpsAlerts.Kind;
import com.mcserver.discordbot.game.ops.SecurityStore.Access;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * The {@code security} module: who has staff access, which sensitive actions nobody looked at yet, and signals about
 * things that look odd. It only shows and asks: people decide, and nobody is punished or loses access by itself.
 */
public final class SecurityModule implements Listener, CommandExecutor, TabCompleter {

    public static final String PERMISSION = "cubora.security";
    public static final String CONSOLE = "CONSOLE";
    private static final String BEGAN = "security.began";
    private static final long DAY = 86_400;

    /** What is waiting for someone, for the overview here and on Discord. */
    public record Overview(int signals, int actions, int access, int reports, int appeals) { }

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final OpsStore ops;
    private final SecurityStore store;
    private final OpsAlerts alerts;
    private final AuditLog audit;
    private final AddressMarks marks;
    /** What everybody online could do at the last look. */
    private final Map<UUID, String> last = new HashMap<>();
    private Set<UUID> operators = Set.of();
    private List<String> nodes = List.of();
    /** The first look only takes stock: who was staff before is no news. */
    private volatile boolean first;
    private BukkitTask timer;
    private long minutes;

    SecurityModule(Plugin plugin, Database db, SettingsService settings, OpsStore ops, OpsAlerts alerts, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.ops = ops;
        this.store = new SecurityStore(db);
        this.alerts = alerts;
        this.audit = audit;
        this.marks = new AddressMarks(plugin.getDataFolder().toPath());
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    public void start() {
        nodes = plugin.getDescription().getPermissions().stream().filter(p -> p.getDefault() == PermissionDefault.OP).map(Permission::getName).filter(StaffPowers::counts).toList();
        first = ops.value(BEGAN).isEmpty();
        last.clear();
        operators = Set.of();
        minutes = 0;
        lookAtEveryone();
        db.async(() -> {
            if (first) ops.value(BEGAN, String.valueOf(now()));
            first = false;
            store.forgetAddresses(now() - settings.getInt("security.address-days") * DAY);
        });
        for (String s : fileProblems()) plugin.getLogger().warning(s);
        timer = Bukkit.getScheduler().runTaskTimer(plugin, this::minute, 20 * 60, 20 * 60);
    }

    public void stop() {
        if (timer != null) timer.cancel();
        timer = null;
        last.clear();
    }

    private void minute() {
        minutes++;
        lookAtEveryone();
        long now = now();
        if (minutes % 5 == 0) db.async(() -> lookAtNumbers(now));
        if (minutes % 1440 == 0) db.async(() -> store.forgetAddresses(now - settings.getInt("security.address-days") * DAY));
    }

    // ---- who may do what

    private void lookAtEveryone() {
        last.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
        for (Player p : Bukkit.getOnlinePlayers()) look(p);
        Set<UUID> now = Bukkit.getOperators().stream().map(OfflinePlayer::getUniqueId).collect(Collectors.toSet());
        if (now.equals(operators)) return;
        operators = now;
        // Operators can also be made and removed while they are away.
        for (OfflinePlayer o : Bukkit.getOperators()) {
            if (!o.isOnline() && o.getName() != null) note(o.getUniqueId(), o.getName(), StaffPowers.OP, false);
        }
        db.async(() -> {
            for (Access a : store.staff()) if (a.powers().equals(StaffPowers.OP) && !now.contains(a.uuid())) changed(a.name(), a.powers(), "", store.see(a.uuid(), a.name(), "", false, now()));
        });
    }

    private void look(Player p) {
        String powers = StaffPowers.of(p.isOp(), nodes, p::hasPermission);
        String before = last.put(p.getUniqueId(), powers);
        if (powers.equals(before)) return;
        if (before != null || !powers.isEmpty()) note(p.getUniqueId(), p.getName(), powers, true);
        else db.async(() -> {
            // Someone without any: only of interest when they had some before.
            Access a = store.access(p.getUniqueId());
            if (a != null && !a.powers().isEmpty()) changed(p.getName(), a.powers(), "", store.see(p.getUniqueId(), p.getName(), "", true, now()));
        });
    }

    private void note(UUID id, String name, String powers, boolean seen) {
        db.async(() -> changed(name, null, powers, store.see(id, name, powers, seen, now())));
    }

    /** Database thread. {@code before} null means that nothing changed. */
    private void changed(String name, String had, String has, String before) {
        if (before == null || first) return;
        String was = had == null ? before : had;
        if (has.isEmpty()) {
            audit.record("cubora", "access.lost", name, StaffPowers.shorten(was));
            return;
        }
        audit.record("cubora", "access.changed", name, StaffPowers.shorten(has));
        alerts.raise(Kind.ACCESS, name + ": " + has.hashCode(), name + (was.isEmpty() ? " now has staff access: " : " has different staff access now: ") + StaffPowers.shorten(has)
                + ". If that is right: /security access " + name + " ok");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        // A moment later, when permission plugins have given out what they give.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (timer != null && p.isOnline()) look(p);
        }, 40);
        if (!settings.getBoolean("security.shared-address") || p.getAddress() == null) return;
        InetAddress address = p.getAddress().getAddress();
        db.async(() -> {
            try {
                String mark = marks.mark(address);
                List<String> banned = mark == null ? List.of() : store.sharedWithBanned(mark, p.getUniqueId(), now());
                if (!banned.isEmpty()) alerts.raise(Kind.ADDRESS, p.getName(), p.getName() + " joined from the same address as " + String.join(", ", banned)
                        + ", who is banned. Families and schools share an address too, so look before you act.");
            } catch (IOException ex) {
                plugin.getLogger().warning("Could not check a shared address: " + ex.getMessage());
            }
        });
    }

    // ---- what looks odd

    private void lookAtNumbers(long now) {
        String day = String.valueOf(now / DAY);
        long burst = settings.getInt("security.staff-burst");
        if (burst > 0) for (SecurityStore.Count c : store.busy(now - 600, burst)) {
            alerts.raise(Kind.BURST, c.who(), c.who() + " punished " + c.count() + " times in 10 minutes. /audit " + c.who() + " shows what they did.");
        }
        long reports = settings.getInt("security.report-count");
        if (reports > 0) for (SecurityStore.Count c : store.reported(now - DAY, reports)) {
            alerts.raise(Kind.REPORTS, c.who() + " " + day, c.count() + " different players reported " + c.who() + " in a day. /reports shows why.");
        }
        long money = settings.getInt("security.money-given");
        if (money > 0) for (SecurityStore.Count c : store.generous(now - DAY, money * 100)) {
            alerts.raise(Kind.MONEY, c.who() + " " + day, c.who() + " gave out " + c.count() / 100 + " in money in a day. /ecolog shows the payments of a player.");
        }
    }

    // ---- for the commands here and on Discord; database thread

    public Overview overview() {
        long now = now();
        return new Overview(ops.count("SELECT COUNT(*) FROM mc_signals WHERE status = 'OPEN'"), waiting().size(),
                (int) store.staff().stream().filter(a -> due(a, now) != null).count(),
                ops.count("SELECT COUNT(*) FROM mc_reports WHERE status <> 'CLOSED'"), ops.count("SELECT COUNT(*) FROM mc_appeals WHERE status = 'OPEN'"));
    }

    public List<AuditLog.Entry> waiting() {
        return store.waiting(settings.get("security.sensitive-actions"), now() - settings.getInt("security.action-days") * DAY);
    }

    public List<Access> staff() {
        return store.staff();
    }

    public String due(Access a, long now) {
        return a.due(now, settings.getInt("security.review-days"), settings.getInt("security.inactive-days"));
    }

    /** Whether this is their own doing, which someone else should look at. */
    private boolean own(String by, String whose) {
        return by.equalsIgnoreCase(whose) && !by.equals(CONSOLE) && !settings.getBoolean("security.self-review");
    }

    public String tick(long id, String by, String note) {
        AuditLog.Entry e = store.action(id);
        if (e == null || !StaffPowers.sensitive(e.action(), settings.get("security.sensitive-actions"))) return "There is no action #" + id + " to look at.";
        if (own(by, e.actor())) return "That is your own action, so someone else has to look at it. (/settings: security.self-review)";
        return store.tick(id, by, note, now()) ? "Ticked off #" + id + ": " + e.actor() + " " + e.action() + " " + e.target() + "." : "Someone ticked that off already.";
    }

    public String decide(long id, boolean handled, String by, String note) {
        OpsStore.Signal s = ops.signal(id);
        if (s == null) return "There is no signal #" + id + ".";
        if (own(by, s.about())) return "That signal is about you, so someone else has to look at it. (/settings: security.self-review)";
        if (!ops.decide(id, handled, by, note, now())) return "Signal #" + id + " was already " + s.status().toLowerCase(Locale.ROOT) + (s.decidedBy().isEmpty() ? "" : " by " + s.decidedBy()) + ".";
        audit.record(by, handled ? "signal.handled" : "signal.dismissed", "#" + id, Kind.label(s.kind()) + (note.isEmpty() ? "" : ": " + note));
        return "Signal #" + id + " is " + (handled ? "handled." : "dismissed.");
    }

    public String approve(String name, String by) {
        Access a = store.access(name);
        if (a == null || a.powers().isEmpty()) return name + " has no staff access.";
        if (own(by, a.name())) return "That is your own access, so someone else has to look at it. (/settings: security.self-review)";
        if (!store.reviewed(a.uuid(), a.powers(), by, now())) return "It changed just now. Look again.";
        audit.record(by, "access.review", a.name(), StaffPowers.shorten(a.powers()));
        return a.name() + " may keep: " + StaffPowers.shorten(a.powers()) + ".";
    }

    // ---- settings that are risky

    private List<String> fileProblems() {
        Path config = plugin.getDataFolder().toPath().resolve("config.yml");
        List<String> out = new ArrayList<>();
        String token = plugin.getConfig().getString("token", "");
        boolean inFile = !token.isBlank() && !token.equals(com.mcserver.discordbot.config.PluginConfig.TOKEN_PLACEHOLDER);
        if (inFile && FileAccess.othersCanRead(config)) {
            out.add("Everyone with an account on this machine can read the bot token in config.yml. Fix it with: chmod 600 " + config + ", or put the token in the environment variable "
                    + com.mcserver.discordbot.config.PluginConfig.TOKEN_VARIABLE + " instead.");
        }
        return out;
    }

    private List<String> settingProblems() {
        List<String> out = new ArrayList<>(fileProblems());
        if (plugin.getConfig().getBoolean("server-admin.allow-console", false)) out.add("Owners can run console commands from Discord (server-admin.allow-console). Whoever gets into their Discord account can too.");
        if (!Bukkit.getOnlineMode() && !settings.isModuleEnabled("login")) out.add("The server does not check accounts (online-mode is false). Without a proxy that does, anyone can join with the name of an operator. Password login prevents that: /settings set login.enabled on.");
        for (String module : List.of("automation", "customcommands", "menus")) if (settings.getBoolean(module + ".console")) out.add("Steps in " + module + " may run console commands (" + module + ".console).");
        if (settings.getBoolean("security.self-review")) out.add("Staff may tick off their own actions (security.self-review).");
        int ops = Bukkit.getOperators().size();
        if (ops > 3) out.add(ops + " players are operators and may do everything. Give staff only the permissions they need.");
        return out;
    }

    // ---- /security

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        String by = sender instanceof Player ? sender.getName() : CONSOLE;
        switch (sub) {
            case "" -> read(sender, this::overview, o -> {
                Msg.info(sender, "Waiting for someone to look at: §f" + o.signals() + "§7 signals, §f" + o.actions() + "§7 staff actions, access of §f" + o.access() + "§7 staff, §f"
                        + o.reports() + "§7 reports and §f" + o.appeals() + "§7 appeals.");
                Msg.info(sender, "/security signals | actions | access | check");
            });
            case "signals" -> read(sender, () -> ops.open(15), list -> {
                if (list.isEmpty()) Msg.ok(sender, "No open signals.");
                for (OpsStore.Signal s : list) Msg.raw(sender, "§f#" + s.id() + " §c" + Kind.label(s.kind()) + " §7" + Durations.format(now() - s.at()) + " ago: §f" + s.text());
                if (!list.isEmpty()) Msg.info(sender, "/security handled <number> [note], or /security dismiss <number> [note] when it was nothing.");
            });
            case "handled", "dismiss" -> number(sender, args, id -> read(sender, () -> decide(id, sub.equals("handled"), by, Lookup.rest(args, 2)), said -> Msg.info(sender, said)));
            case "actions" -> read(sender, this::waiting, list -> {
                if (list.isEmpty()) Msg.ok(sender, "Every sensitive action was looked at.");
                for (AuditLog.Entry e : list.subList(0, Math.min(15, list.size()))) {
                    Msg.raw(sender, "§f#" + e.id() + " §7" + Durations.format(Math.max(0, now() - e.createdAt())) + " ago §e" + e.actor() + " §f" + e.action() + " §e" + e.target()
                            + (e.detail().isEmpty() ? "" : " §7" + e.detail()));
                }
                if (!list.isEmpty()) Msg.info(sender, (list.size() > 15 ? list.size() - 15 + " more. " : "") + "/security ok <number> [note] ticks one off.");
            });
            case "ok" -> number(sender, args, id -> read(sender, () -> tick(id, by, Lookup.rest(args, 2)), said -> Msg.info(sender, said)));
            case "access" -> access(sender, by, args);
            case "check" -> {
                List<String> found = settingProblems();
                if (found.isEmpty()) Msg.ok(sender, "Nothing risky was found in the settings Cubora knows.");
                for (String s : found) Msg.raw(sender, "§e- §f" + s);
            }
            default -> Msg.info(sender, "/security [signals | handled|dismiss <number> [note] | actions | ok <number> [note] | access [player [ok]] | check]");
        }
        return true;
    }

    private void number(CommandSender sender, String[] args, Consumer<Long> then) {
        String raw = args.length > 1 ? args[1].replace("#", "") : "";
        if (raw.matches("\\d{1,15}")) then.accept(Long.parseLong(raw));
        else Msg.err(sender, "Which number? It is in the list.");
    }

    private <T> void read(CommandSender sender, java.util.function.Supplier<T> work, Consumer<T> then) {
        Tasks.db(plugin, db, work, r -> {
            if (r == null) Msg.err(sender, "That did not work. See the console.");
            else then.accept(r);
        });
    }

    private void access(CommandSender sender, String by, String[] args) {
        if (args.length > 2 && args[2].equalsIgnoreCase("ok")) {
            read(sender, () -> approve(args[1], by), said -> Msg.info(sender, said));
            return;
        }
        long now = now();
        read(sender, this::staff, list -> {
            if (args.length > 1) {
                Access a = list.stream().filter(x -> x.name().equalsIgnoreCase(args[1])).findFirst().orElse(null);
                if (a == null) {
                    Msg.err(sender, args[1] + " has no staff access that I know of. I see permissions when someone joins.");
                    return;
                }
                Msg.info(sender, "§f" + a.name() + "§7 may: §f" + (a.powers().equals(StaffPowers.OP) ? "everything (operator)" : a.powers()));
                Msg.info(sender, "Like this for " + Durations.format(now - a.since()) + (a.reviewedAt() == 0 ? ", never looked at." : ", looked at by " + a.reviewedBy() + " " + Durations.format(now - a.reviewedAt()) + " ago."));
                Msg.info(sender, "Right like this: /security access " + a.name() + " ok. Not right: take it away with " + (a.powers().equals(StaffPowers.OP) ? "/deop " + a.name() : "your permissions plugin") + ".");
                return;
            }
            if (list.isEmpty()) Msg.info(sender, "Nobody with staff access was seen yet.");
            for (Access a : list) {
                String due = due(a, now);
                Msg.raw(sender, (due == null ? "§a" : "§e") + a.name() + " §7" + StaffPowers.shorten(a.powers()) + ", " + (a.lastSeen() == 0 ? "not seen yet" : "seen " + Durations.format(Math.max(0, now - a.lastSeen())) + " ago")
                        + (due == null ? "" : " §e" + due));
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERMISSION)) return List.of();
        if (args.length == 1) return Lookup.matching(List.of("signals", "handled", "dismiss", "actions", "ok", "access", "check"), args);
        if (!args[0].equalsIgnoreCase("access")) return List.of();
        return args.length == 2 ? Lookup.matching(Lookup.onlineNames(), args) : args.length == 3 ? Lookup.matching(List.of("ok"), args) : List.of();
    }
}
