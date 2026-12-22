package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.chat.ChatFilterListener;
import com.mcserver.discordbot.game.chat.ChatFilterRules;
import com.mcserver.discordbot.game.ops.OpsAlerts.Kind;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.guild.antiraid.RaidDetector;
import com.mcserver.discordbot.settings.SettingsService;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.net.InetAddress;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code joinguard} module: notices many new players at once, can keep strangers out for a while, and stops the same
 * message from many players and links from newcomers. It never bans, and who was here before can always come in.
 */
public final class JoinGuardModule implements Listener, CommandExecutor, TabCompleter {

    public static final String PERMISSION = "minecord.joinguard";
    private static final String KEY = "minecraft";
    private static final Set<String> WHISPERS = Set.of("msg", "tell", "w", "whisper", "m", "pm", "dm", "message");
    private static final Set<String> ANSWERS = Set.of("r", "reply");

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final OpsAlerts alerts;
    private final AuditLog audit;
    private final RaidDetector flood = new RaidDetector();
    private final WaveDetector waves = new WaveDetector();
    private final Map<UUID, InetAddress> addresses = new ConcurrentHashMap<>();
    private volatile long lockedUntil;
    private volatile int refused;

    JoinGuardModule(Plugin plugin, Database db, SettingsService settings, OpsAlerts alerts, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.alerts = alerts;
        this.audit = audit;
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    public void start() {
        for (Player p : Bukkit.getOnlinePlayers()) if (p.getAddress() != null) addresses.put(p.getUniqueId(), p.getAddress().getAddress());
    }

    public void stop() {
        lockedUntil = 0;
        refused = 0;
        flood.lift(KEY);
        waves.clear();
        addresses.clear();
    }

    // ---- the door

    /** Not on the main thread, so asking the database is fine here. */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        long perAddress = settings.getInt("joinguard.per-address");
        if (perAddress > 0 && !e.getAddress().isLoopbackAddress()) {
            long same = addresses.entrySet().stream().filter(a -> !a.getKey().equals(e.getUniqueId()) && a.getValue().equals(e.getAddress())).count();
            if (same >= perAddress) {
                refuse(e, "Too many players are already on from your address.");
                return;
            }
        }
        boolean known;
        try {
            known = db.queryOne("SELECT 1 FROM players WHERE uuid = ?", r -> 1, e.getUniqueId().toString()) != null || Bukkit.getOfflinePlayer(e.getUniqueId()).hasPlayedBefore();
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Could not look up a new player: " + ex.getMessage());
            return; // better let a stranger in than lock everyone out
        }
        if (known) return;
        long now = now();
        int minutes = (int) settings.getInt("joinguard.lock-minutes");
        RaidDetector.Result r = flood.join(KEY, now, (int) settings.getInt("joinguard.joins"), (int) settings.getInt("joinguard.seconds"), minutes * 60);
        boolean auto = settings.getBoolean("joinguard.auto-lock");
        if (r == RaidDetector.Result.RAID_STARTED) {
            if (auto) lockedUntil = Math.max(lockedUntil, now + minutes * 60L);
            alerts.raise(Kind.RAID, "flood " + BackupFiles.stamp(now), settings.getInt("joinguard.joins") + " new players came within " + settings.getInt("joinguard.seconds") + " seconds. "
                    + (auto ? "Players who were never here can't join for " + minutes + " minutes. /joinguard unlock opens the door." : "/joinguard lock keeps strangers out for a while."));
            if (auto) audit.record("minecord", "joinguard.lock", "", "join flood, " + minutes + " minutes");
        }
        if (lockedUntil > now) {
            refused++;
            refuse(e, "The server is closed for new players for a short while. Please try again in " + Durations.format(lockedUntil - now) + ".");
        }
    }

    private static void refuse(AsyncPlayerPreLoginEvent e, String why) {
        e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text(Msg.tr(null, why)));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        if (e.getPlayer().getAddress() != null) addresses.put(e.getPlayer().getUniqueId(), e.getPlayer().getAddress().getAddress());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        addresses.remove(e.getPlayer().getUniqueId());
    }

    // ---- messages

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        String no = problem(e.getPlayer(), PlainTextComponentSerializer.plainText().serialize(e.message()));
        if (no == null) return;
        e.setCancelled(true);
        Msg.err(e.getPlayer(), no);
    }

    /** Bots that are stopped in chat go on with private messages. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String text = whispered(e.getMessage());
        String no = text == null ? null : problem(e.getPlayer(), text);
        if (no == null) return;
        e.setCancelled(true);
        Msg.err(e.getPlayer(), no);
    }

    /** What a command says to someone in private, or null when it does not. Pure. */
    static String whispered(String line) {
        String[] parts = line.strip().split("\\s+", 3);
        String name = parts[0].substring(Math.min(1, parts[0].length())).toLowerCase(Locale.ROOT);
        name = name.substring(name.indexOf(':') + 1);
        if (WHISPERS.contains(name)) return parts.length == 3 ? parts[2] : null;
        return ANSWERS.contains(name) && parts.length > 1 ? line.strip().split("\\s+", 2)[1] : null;
    }

    private String problem(Player p, String text) {
        if (p.hasPermission(ChatFilterListener.BYPASS)) return null;
        boolean link = ChatFilterRules.hasLink(text);
        long newcomer = settings.getInt("joinguard.newcomer-minutes");
        if (link && p.getStatistic(Statistic.PLAY_ONE_MINUTE) / 1200L < newcomer) return "You can send links after you have played for " + newcomer + " minutes.";
        if (!settings.getBoolean("joinguard.waves")) return null;
        long now = now();
        int people = waves.see(text, link, p.getUniqueId().toString(), now, settings.getInt("joinguard.wave-seconds"));
        if (people < settings.getInt("joinguard.wave-players")) return null;
        // One signal per ten minutes: a wave is many messages. The text is not stored, only who sent the last one.
        alerts.raise(Kind.WAVE, "wave " + now / 600, people + " players sent the same message shortly after each other, " + p.getName() + " was the last. Further ones are stopped.");
        return "Several players just sent that message, so it was not sent.";
    }

    // ---- /joinguard

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        long now = now();
        switch (args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT)) {
            case "status" -> {
                Msg.info(sender, lockedUntil > now ? "§eNew players can't join for another " + Durations.format(lockedUntil - now) + ". " + refused + " were refused." : "The door is open for everyone.");
                Msg.info(sender, "A flood is " + settings.getInt("joinguard.joins") + " new players in " + settings.getInt("joinguard.seconds") + " seconds. Then "
                        + (settings.getBoolean("joinguard.auto-lock") ? "the door closes for new players for " + settings.getInt("joinguard.lock-minutes") + " minutes." : "staff get a signal.")
                        + " /joinguard lock [time] | unlock");
            }
            case "lock" -> {
                long length = args.length > 1 ? Durations.parseSeconds(args[1]).orElse(-1) : settings.getInt("joinguard.lock-minutes") * 60;
                if (length < 60 || length > 7 * 86_400) {
                    Msg.err(sender, "Say for how long, from 1m to 7d: /joinguard lock 30m");
                    return true;
                }
                lockedUntil = now + length;
                refused = 0;
                audit.record(sender.getName(), "joinguard.lock", "", Durations.format(length));
                Msg.ok(sender, "Players who were never here can't join for " + Durations.format(length) + ". Everyone else can. A restart also opens the door.");
            }
            case "unlock" -> {
                boolean was = lockedUntil > now;
                lockedUntil = 0;
                flood.lift(KEY);
                if (was) audit.record(sender.getName(), "joinguard.unlock", "", refused + " were refused");
                Msg.ok(sender, was ? "The door is open again. " + refused + " new players were refused." : "The door was not closed.");
            }
            default -> Msg.info(sender, "/joinguard [status | lock [time] | unlock]");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 && sender.hasPermission(PERMISSION) ? Lookup.matching(List.of("status", "lock", "unlock"), args) : List.of();
    }
}
