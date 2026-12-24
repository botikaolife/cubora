package com.mcserver.discordbot.game.staff;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.game.util.Toggles;
import com.mcserver.discordbot.settings.SettingsService;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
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
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code staff} module: {@code /vanish}, {@code /staffchat} ({@code /sc}), {@code /maintenance},
 * {@code /restartwarn} and {@code /wlrequests}. Sub-features: {@code staff.vanish}, {@code staff.staffchat},
 * {@code staff.whitelist-requests}; {@code staff.maintenance-mode} holds whether maintenance is on, and
 * {@code staff.restart-shutdown} whether the restart countdown really stops the server.
 *
 * <p>Vanish and staff-chat mode last for the session. Switching the module off shows every vanished player again,
 * cancels a running restart countdown and lets everyone join (maintenance is not enforced while it is off; the
 * stored maintenance value is kept). Maintenance, whitelist decisions and restarts are written to the audit trail.
 */
public final class StaffModule implements CommandExecutor, TabCompleter, Listener {

    public static final String SEE_VANISHED = "cubora.staff.vanish.see";
    public static final String STAFF_CHAT = "cubora.staff.chat";
    public static final String MAINTENANCE_BYPASS = "cubora.staff.maintenance.bypass";
    public static final String WHITELIST = "cubora.staff.whitelist";

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final WhitelistStore whitelist;
    private final AuditLog audit;
    private final Set<UUID> vanished = ConcurrentHashMap.newKeySet();
    private final Set<UUID> chatMode = ConcurrentHashMap.newKeySet();
    private BukkitTask restart;
    private long restartLeft;

    public StaffModule(Plugin plugin, Database db, SettingsService settings, WhitelistStore whitelist, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.whitelist = whitelist;
        this.audit = audit;
    }

    public void stop() {
        for (UUID id : vanished) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) for (Player other : Bukkit.getOnlinePlayers()) other.showPlayer(plugin, p);
        }
        vanished.clear();
        chatMode.clear();
        cancelRestart();
    }

    public boolean isVanished(UUID player) {
        return vanished.contains(player);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String actor = sender instanceof Player p ? p.getName() : "console";
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "vanish" -> vanish(sender);
            case "staffchat" -> staffChat(sender, args);
            case "maintenance" -> maintenance(sender, args, actor);
            case "restartwarn" -> restartWarn(sender, args, actor);
            case "wlrequests" -> requests(sender, args, actor);
            default -> Msg.err(sender, "Unknown command.");
        }
        return true;
    }

    // ---- vanish --------------------------------------------------------------------------------------

    private void vanish(CommandSender sender) {
        if (!Toggles.on(settings, sender, "staff.vanish", "Vanish")) return;
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can vanish.");
            return;
        }
        if (vanished.remove(player.getUniqueId())) {
            for (Player other : Bukkit.getOnlinePlayers()) other.showPlayer(plugin, player);
            Msg.ok(sender, "You are visible again.");
        } else {
            vanished.add(player.getUniqueId());
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (other != player && !other.hasPermission(SEE_VANISHED)) other.hidePlayer(plugin, player);
            }
            Msg.ok(sender, "You are vanished: players without " + SEE_VANISHED + " cannot see you, and your quit is silent.");
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player joined = event.getPlayer();
        if (joined.hasPermission(SEE_VANISHED)) return;
        for (UUID id : vanished) {
            Player v = Bukkit.getPlayer(id);
            if (v != null) joined.hidePlayer(plugin, v);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (vanished.remove(id)) event.quitMessage(null);
        chatMode.remove(id);
    }

    // ---- staff chat -----------------------------------------------------------------------------------

    private void staffChat(CommandSender sender, String[] args) {
        if (!Toggles.on(settings, sender, "staff.staffchat", "Staff chat")) return;
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                Msg.info(sender, "Usage: /staffchat <message>");
                return;
            }
            boolean on = chatMode.add(player.getUniqueId());
            if (!on) chatMode.remove(player.getUniqueId());
            Msg.ok(sender, on ? "Your chat now goes to staff only. /sc again to stop." : "Your chat goes to everyone again.");
            return;
        }
        broadcastStaff(sender.getName(), String.join(" ", args));
    }

    private void broadcastStaff(String from, String text) {
        String line = "\u00a78[\u00a7cStaff\u00a78] \u00a7e" + from + "\u00a77: \u00a7f" + text.replace('\u00a7', '&');
        for (Player p : Bukkit.getOnlinePlayers()) if (p.hasPermission(STAFF_CHAT)) p.sendMessage(line);
        Bukkit.getConsoleSender().sendMessage(line);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player p = event.getPlayer();
        if (!chatMode.contains(p.getUniqueId()) || !settings.getBoolean("staff.staffchat") || !p.hasPermission(STAFF_CHAT)) return;
        event.setCancelled(true);
        broadcastStaff(p.getName(), PlainTextComponentSerializer.plainText().serialize(event.message()));
    }

    // ---- maintenance ----------------------------------------------------------------------------------

    private void maintenance(CommandSender sender, String[] args, String actor) {
        boolean now = settings.getBoolean("staff.maintenance-mode");
        if (args.length == 0) {
            Msg.info(sender, "Maintenance is " + (now ? "on" : "off") + ". Use /maintenance on|off.");
            return;
        }
        boolean want;
        if (args[0].equalsIgnoreCase("on")) want = true;
        else if (args[0].equalsIgnoreCase("off")) want = false;
        else {
            Msg.info(sender, "Usage: /maintenance [on|off]");
            return;
        }
        if (want == now) {
            Msg.info(sender, "Maintenance is already " + (now ? "on" : "off") + ".");
            return;
        }
        int kicked;
        try {
            kicked = setMaintenance(want, actor);
        } catch (RuntimeException e) {
            Msg.err(sender, "Could not save the change: " + e.getMessage());
            return;
        }
        if (want) {
            Msg.ok(sender, "Maintenance is on. " + kicked + " player" + (kicked == 1 ? " was" : "s were") + " disconnected; only staff with "
                    + MAINTENANCE_BYPASS + " can join.");
        } else {
            Msg.ok(sender, "Maintenance is off. Everyone can join again.");
        }
    }

    /** Switches maintenance on or off, audits it and returns how many players were disconnected. Main thread only. */
    public int setMaintenance(boolean want, String actor) {
        settings.set("staff.maintenance-mode", Boolean.toString(want), actor);
        audit.record(actor, want ? "maintenance-on" : "maintenance-off", "", "");
        int kicked = 0;
        if (want) {
            for (Player p : new ArrayList<>(Bukkit.getOnlinePlayers())) {
                if (!p.hasPermission(MAINTENANCE_BYPASS)) {
                    p.kickPlayer(Msg.tr(p, "The server is in maintenance. Please come back later."));
                    kicked++;
                }
            }
        }
        return kicked;
    }

    /** Whoever is let in was put on the whitelist some other way, so their request is settled. */
    @EventHandler
    public void onLetIn(PlayerJoinEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        long now = Instant.now().getEpochSecond();
        db.async(() -> whitelist.decide(id, true, "whitelist", now));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onLogin(PlayerLoginEvent event) {
        Player p = event.getPlayer();
        if (event.getResult() == PlayerLoginEvent.Result.ALLOWED && settings.getBoolean("staff.maintenance-mode")
                && !p.hasPermission(MAINTENANCE_BYPASS)) {
            event.disallow(PlayerLoginEvent.Result.KICK_OTHER, Msg.tr(event.getPlayer(), "The server is in maintenance. Please come back later."));
            return;
        }
        if (event.getResult() == PlayerLoginEvent.Result.KICK_WHITELIST && settings.getBoolean("staff.whitelist-requests")) {
            UUID id = p.getUniqueId();
            String name = p.getName();
            long now = Instant.now().getEpochSecond();
            event.setKickMessage("You are not on the whitelist. Your request was recorded; staff will review it.");
            Tasks.db(plugin, db, () -> whitelist.request(id, name, now), pending -> {
                if (Boolean.TRUE.equals(pending)) {
                    for (Player staff : Bukkit.getOnlinePlayers()) {
                        if (staff.hasPermission(WHITELIST)) Msg.info(staff, name + " asked to join (not whitelisted). /wlrequests approve " + name);
                    }
                }
            });
        }
    }

    // ---- restart warnings -----------------------------------------------------------------------------

    private void restartWarn(CommandSender sender, String[] args, String actor) {
        if (args.length == 0) {
            Msg.info(sender, restart != null ? "A restart is due in " + Durations.format(restartLeft) + ". /restartwarn cancel to stop it."
                    : "Usage: /restartwarn <time> [reason] | /restartwarn cancel   (time: 30s, 5m, 1h)");
            return;
        }
        if (args[0].equalsIgnoreCase("cancel")) {
            if (restart == null) {
                Msg.info(sender, "No restart is planned.");
                return;
            }
            cancelRestart();
            Bukkit.broadcastMessage("\u00a7a[Server] The planned restart was cancelled.");
            audit.record(actor, "restart-cancel", "", "");
            return;
        }
        OptionalLong seconds = Durations.parseSeconds(args[0]);
        if (seconds.isEmpty() || seconds.getAsLong() < 5 || seconds.getAsLong() > StaffRules.MAX_RESTART_SECONDS) {
            Msg.err(sender, "Give a time from 5s to 1h, for example 5m.");
            return;
        }
        String reason = args.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)) : "";
        cancelRestart();
        long start = seconds.getAsLong();
        restartLeft = start;
        boolean shutdown = settings.getBoolean("staff.restart-shutdown");
        restart = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (restartLeft <= 0) {
                cancelRestart();
                Bukkit.broadcastMessage("\u00a7c[Server] Restarting now.");
                if (shutdown) Bukkit.shutdown();
                return;
            }
            if (StaffRules.warnNow(restartLeft, start)) {
                Bukkit.broadcastMessage("\u00a7c[Server] Restart in " + Durations.format(restartLeft) + (reason.isEmpty() ? "." : ": " + reason));
            }
            restartLeft--;
        }, 0L, 20L);
        audit.record(actor, "restart-planned", "", Durations.format(start) + (reason.isEmpty() ? "" : " - " + reason));
        Msg.ok(sender, "Restart planned in " + Durations.format(start) + (shutdown ? "." : " (staff.restart-shutdown is off: players are warned, the server keeps running)."));
    }

    private void cancelRestart() {
        if (restart != null) restart.cancel();
        restart = null;
    }

    // ---- whitelist requests ---------------------------------------------------------------------------

    private void requests(CommandSender sender, String[] args, String actor) {
        if (!Toggles.on(settings, sender, "staff.whitelist-requests", "Whitelist requests")) return;
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("list")) {
            Tasks.db(plugin, db, whitelist::pending, rows -> {
                if (rows == null) Msg.err(sender, "Could not read the requests. See the console.");
                else if (rows.isEmpty()) Msg.info(sender, "No whitelist requests are waiting.");
                else {
                    long now = Instant.now().getEpochSecond();
                    Msg.info(sender, "Waiting whitelist requests:");
                    for (WhitelistStore.Request r : rows) {
                        Msg.raw(sender, "\u00a7e" + r.name() + " \u00a77asked " + Durations.format(now - r.requestedAt()) + " ago");
                    }
                    Msg.info(sender, "/wlrequests approve <name> or /wlrequests deny <name>");
                }
            });
            return;
        }
        if ((!sub.equals("approve") && !sub.equals("deny")) || args.length < 2) {
            Msg.info(sender, "Usage: /wlrequests [list] | approve <name> | deny <name>");
            return;
        }
        boolean approve = sub.equals("approve");
        long now = Instant.now().getEpochSecond();
        Tasks.db(plugin, db, () -> whitelist.decide(args[1], approve, actor, now), req -> {
            if (req == null) {
                Msg.err(sender, "No waiting request from " + args[1] + ".");
                return;
            }
            if (approve) {
                OfflinePlayer target = Bukkit.getOfflinePlayer(req.uuid());
                target.setWhitelisted(true);
            }
            audit.record(actor, approve ? "whitelist-approve" : "whitelist-deny", req.name(), "");
            Msg.ok(sender, req.name() + (approve ? " is now whitelisted." : "'s request was denied."));
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        List<String> options = switch (name) {
            case "maintenance" -> args.length == 1 ? List.of("on", "off") : List.of();
            case "restartwarn" -> args.length == 1 ? List.of("cancel", "30s", "1m", "5m", "10m") : List.of();
            case "wlrequests" -> args.length == 1 ? List.of("list", "approve", "deny") : List.of();
            default -> List.of();
        };
        String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.startsWith(typed)).toList();
    }
}
