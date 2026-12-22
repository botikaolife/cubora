package com.mcserver.discordbot.game.report;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.social.SocialRules;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code reports} module: players use {@code /report <player> <reason>} (the reporter's position is kept as the
 * evidence location; at most one report per {@code reports.cooldown-seconds}); staff with {@value #STAFF} use
 * {@code /reports [list] | view <id> | claim <id> | close <id> <resolution> | tp <id>}. New reports alert online staff.
 * Closing is audited; reports are never deleted.
 */
public final class ReportCommands implements CommandExecutor, TabCompleter {

    public static final String STAFF = "minecord.reports.staff";
    public static final int MAX_REASON = 200;

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final ReportStore store;
    private final PlayerDirectory directory;
    private final AuditLog audit;
    private final Map<UUID, Long> lastReport = new ConcurrentHashMap<>();
    private Listener listener = (by, target, reason) -> { };

    /** Told about each new report, on the main thread. */
    @FunctionalInterface
    public interface Listener {
        void reported(Player by, String target, String reason);
    }

    public void onReport(Listener to) {
        this.listener = to;
    }

    public ReportCommands(Plugin plugin, Database db, SettingsService settings, ReportStore store, PlayerDirectory directory, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.directory = directory;
        this.audit = audit;
    }

    public void clear() {
        lastReport.clear();
    }

    /** Seconds left before a player may report again; 0 when they may. Pure. */
    public static long cooldownLeft(Long last, long now, long cooldown) {
        if (last == null) return 0;
        return Math.max(0, last + cooldown - now);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("report")) report(sender, args);
        else staff(sender, args);
        return true;
    }

    private void report(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can report.");
            return;
        }
        String reason = SocialRules.message(args, 1);
        if (args.length < 2 || reason == null) {
            Msg.info(sender, "Usage: /report <player> <what happened>");
            return;
        }
        if (reason.length() > MAX_REASON) reason = reason.substring(0, MAX_REASON);
        long now = Instant.now().getEpochSecond();
        long left = cooldownLeft(lastReport.get(player.getUniqueId()), now, settings.getInt("reports.cooldown-seconds"));
        if (left > 0) {
            Msg.err(sender, "Please wait " + Durations.format(left) + " before sending another report.");
            return;
        }
        String targetName = args[0];
        Player online = Bukkit.getPlayerExact(targetName);
        if (online == player) {
            Msg.err(sender, "You can't report yourself.");
            return;
        }
        Location at = player.getLocation();
        String world = at.getWorld().getName();
        int x = at.getBlockX(), y = at.getBlockY(), z = at.getBlockZ();
        String finalReason = reason;
        lastReport.put(player.getUniqueId(), now);
        Tasks.db(plugin, db, () -> {
            PlayerDirectory.Known who = online != null ? new PlayerDirectory.Known(online.getUniqueId(), online.getName()) : directory.find(targetName);
            if (who == null) return null;
            long id = store.add(player.getUniqueId(), player.getName(), who.uuid(), who.name(), finalReason, world, x, y, z, now);
            return new Object[] {id, who.name()};
        }, result -> {
            if (result == null) {
                lastReport.remove(player.getUniqueId());
                Msg.err(sender, "No player called " + targetName + " has been here.");
                return;
            }
            Msg.ok(sender, "Thank you. Your report (#" + result[0] + ") was sent to staff.");
            for (Player staff : Bukkit.getOnlinePlayers()) {
                if (staff.hasPermission(STAFF)) {
                    Msg.info(staff, "New report #" + result[0] + ": " + player.getName() + " reported " + result[1] + ": " + finalReason
                            + " (/reports view " + result[0] + ")");
                }
            }
            if (player.isOnline()) listener.reported(player, (String) result[1], finalReason);
        });
    }

    private void staff(CommandSender sender, String[] args) {
        if (!sender.hasPermission(STAFF)) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("list")) {
            Tasks.db(plugin, db, store::unresolved, rows -> {
                if (rows == null) Msg.err(sender, "Could not read reports. See the console.");
                else if (rows.isEmpty()) Msg.info(sender, "No open reports.");
                else {
                    long now = Instant.now().getEpochSecond();
                    Msg.info(sender, "Open reports:");
                    for (ReportStore.Report r : rows) {
                        Msg.raw(sender, "\u00a7e#" + r.id() + " \u00a7f" + r.targetName() + " \u00a77by " + r.reporterName() + ", "
                                + Durations.format(now - r.createdAt()) + " ago" + ("CLAIMED".equals(r.status()) ? " \u00a7b(" + r.assignee() + ")" : "")
                                + "\u00a77: " + r.reason());
                    }
                }
            });
            return;
        }
        if (args.length < 2 || !args[1].matches("\\d{1,12}")) {
            Msg.info(sender, "Usage: /reports [list] | view <id> | claim <id> | close <id> <resolution> | tp <id>");
            return;
        }
        long id = Long.parseLong(args[1]);
        long now = Instant.now().getEpochSecond();
        String by = sender.getName();
        switch (sub) {
            case "view" -> Tasks.db(plugin, db, () -> store.get(id), r -> {
                if (r == null) {
                    Msg.err(sender, "No report #" + id + ".");
                    return;
                }
                Msg.info(sender, "Report #" + r.id() + " (" + r.status().toLowerCase(Locale.ROOT) + ")");
                Msg.raw(sender, "\u00a77Reported: \u00a7f" + r.targetName() + " \u00a77by \u00a7f" + r.reporterName() + " \u00a77"
                        + Durations.format(now - r.createdAt()) + " ago");
                Msg.raw(sender, "\u00a77Reason: \u00a7f" + r.reason());
                if (r.world() != null) Msg.raw(sender, "\u00a77Where: \u00a7f" + r.world() + " " + r.x() + " " + r.y() + " " + r.z() + " \u00a77(/reports tp " + id + ")");
                if (r.assignee() != null) Msg.raw(sender, "\u00a77Handled by: \u00a7f" + r.assignee());
                if (r.resolution() != null) Msg.raw(sender, "\u00a77Resolution: \u00a7f" + r.resolution());
            });
            case "claim" -> Tasks.db(plugin, db, () -> store.claim(id, by, now), ok -> {
                if (Boolean.TRUE.equals(ok)) Msg.ok(sender, "You are handling report #" + id + ".");
                else Msg.err(sender, "Report #" + id + " is closed or does not exist.");
            });
            case "close" -> {
                String resolution = SocialRules.message(args, 2);
                if (resolution == null) {
                    Msg.info(sender, "Usage: /reports close <id> <what was done>");
                    return;
                }
                Tasks.db(plugin, db, () -> store.close(id, by, resolution.length() > MAX_REASON ? resolution.substring(0, MAX_REASON) : resolution, now)
                        ? store.get(id) : null, r -> {
                    if (r == null) {
                        Msg.err(sender, "Report #" + id + " is already closed or does not exist.");
                        return;
                    }
                    audit.record(by, "report-close", r.targetName(), "#" + id + ": " + resolution);
                    Msg.ok(sender, "Report #" + id + " closed.");
                    Player reporter = Bukkit.getPlayer(r.reporter());
                    if (reporter != null) Msg.info(reporter, "Your report #" + id + " was handled by staff. Thank you.");
                });
            }
            case "tp" -> {
                if (!(sender instanceof Player player)) {
                    Msg.err(sender, "Only players can teleport.");
                    return;
                }
                Tasks.db(plugin, db, () -> store.get(id), r -> {
                    World w = r == null || r.world() == null ? null : Bukkit.getWorld(r.world());
                    if (w == null) {
                        Msg.err(sender, "That report has no place in a loaded world.");
                        return;
                    }
                    player.teleport(new Location(w, r.x() + 0.5, r.y(), r.z() + 0.5));
                    Msg.ok(sender, "Teleported to where report #" + id + " was made.");
                });
            }
            default -> Msg.info(sender, "Usage: /reports [list] | view <id> | claim <id> | close <id> <resolution> | tp <id>");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String typed = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if (command.getName().equalsIgnoreCase("reports")) {
            for (String s : List.of("list", "view", "claim", "close", "tp")) if (s.startsWith(typed)) out.add(s);
        } else {
            for (Player p : Bukkit.getOnlinePlayers()) if (p != sender && p.getName().toLowerCase(Locale.ROOT).startsWith(typed)) out.add(p.getName());
        }
        return out;
    }
}
