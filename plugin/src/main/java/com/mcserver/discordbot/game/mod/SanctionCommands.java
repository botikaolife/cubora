package com.mcserver.discordbot.game.mod;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.staff.StaffRules;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Part of the {@code moderation} module: {@code /kick}, {@code /ban}, {@code /tempban}, {@code /unban} and
 * {@code /modhistory} (mutes, warnings, bans and kicks of one player together). Bans are enforced at login by this
 * class as a listener, so they are only enforced while moderation is on; switching it off keeps every row.
 *
 * <p>Hierarchy is checked when the action runs: nobody may act on themselves, an online target with
 * {@value ModCommands#EXEMPT_PERMISSION} is exempt, and a player may only act on someone with a strictly lower
 * staff level ({@code minecord.staff.level.<n>}). Every ban, kick and unban is written to the audit trail.
 */
public final class SanctionCommands implements CommandExecutor, TabCompleter, Listener {

    private final Plugin plugin;
    private final Database db;
    private final SanctionStore store;
    private final ModService mod;
    private final PlayerDirectory directory;
    private final AuditLog audit;

    public SanctionCommands(Plugin plugin, Database db, SanctionStore store, ModService mod, PlayerDirectory directory, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
        this.mod = mod;
        this.directory = directory;
        this.audit = audit;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        switch (name) {
            case "kick" -> kick(sender, args);
            case "ban" -> ban(sender, args, false);
            case "tempban" -> ban(sender, args, true);
            case "unban" -> unban(sender, args);
            case "modhistory" -> history(sender, args);
            default -> Msg.err(sender, "Unknown command.");
        }
        return true;
    }

    private void kick(CommandSender sender, String[] args) {
        if (args.length == 0) {
            Msg.info(sender, "Usage: /kick <player> [reason...]");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            Msg.err(sender, args[0] + " is not online.");
            return;
        }
        if (!allowed(sender, target.getUniqueId(), target.getName())) return;
        PunishRules.Reason reason = PunishRules.reasonFrom(args, 1);
        if (!reason.ok()) {
            Msg.err(sender, reason.error());
            return;
        }
        UUID actor = sender instanceof Player p ? p.getUniqueId() : null;
        long now = Instant.now().getEpochSecond();
        UUID id = target.getUniqueId();
        String targetName = target.getName();
        target.kickPlayer("You were kicked: " + reason.text());
        db.async(() -> store.add(id, targetName, actor, sender.getName(), Sanction.KICK, reason.text(), now, null));
        audit.record(sender.getName(), "kick", targetName, reason.text());
        staffNotice(sender, sender.getName() + " kicked " + targetName + ": " + reason.text());
    }

    private void ban(CommandSender sender, String[] args, boolean temporary) {
        int reasonFrom = temporary ? 2 : 1;
        if (args.length < reasonFrom) {
            Msg.info(sender, temporary ? "Usage: /tempban <player> <length> [reason...]  (length: 30m, 12h, 7d, 1w)" : "Usage: /ban <player> [reason...]");
            return;
        }
        Long seconds = null;
        if (temporary) {
            PunishRules.Length length = PunishRules.parseLength(args[1]);
            if (!length.ok() || length.permanent()) {
                Msg.err(sender, length.ok() ? "For a permanent ban use /ban." : length.error());
                return;
            }
            seconds = length.seconds();
        }
        PunishRules.Reason reason = PunishRules.reasonFrom(args, reasonFrom);
        if (!reason.ok()) {
            Msg.err(sender, reason.error());
            return;
        }
        Long finalSeconds = seconds;
        UUID actor = sender instanceof Player p ? p.getUniqueId() : null;
        resolve(sender, args[0], (uuid, name) -> {
            if (!allowed(sender, uuid, name)) return;
            long now = Instant.now().getEpochSecond();
            Long expires = finalSeconds == null ? null : now + finalSeconds;
            Tasks.db(plugin, db, () -> store.add(uuid, name, actor, sender.getName(), Sanction.BAN, reason.text(), now, expires), id -> {
                if (id == null || id == 0) {
                    Msg.err(sender, "Could not save the ban - nothing was changed. See the console.");
                    return;
                }
                Sanction ban = new Sanction(id, uuid, name, sender.getName(), Sanction.BAN, reason.text(), now, expires, null, null);
                Player online = Bukkit.getPlayer(uuid);
                if (online != null) online.kickPlayer(ban.joinMessage(now));
                String length = expires == null ? "permanently" : "for " + Durations.format(finalSeconds);
                audit.record(sender.getName(), "ban", name, length + ": " + reason.text());
                staffNotice(sender, sender.getName() + " banned " + name + " " + length + " (case B" + id + "): " + reason.text());
            });
        });
    }

    private void unban(CommandSender sender, String[] args) {
        if (args.length == 0) {
            Msg.info(sender, "Usage: /unban <player>");
            return;
        }
        resolve(sender, args[0], (uuid, name) -> {
            long now = Instant.now().getEpochSecond();
            Tasks.db(plugin, db, () -> store.unban(uuid, now, sender.getName()), n -> {
                if (n == null) Msg.err(sender, "Could not lift the ban. See the console.");
                else if (n == 0) Msg.info(sender, name + " is not banned.");
                else {
                    audit.record(sender.getName(), "unban", name, "");
                    staffNotice(sender, sender.getName() + " lifted " + name + "'s ban.");
                }
            });
        });
    }

    private void history(CommandSender sender, String[] args) {
        if (args.length == 0) {
            Msg.info(sender, "Usage: /modhistory <player>");
            return;
        }
        resolve(sender, args[0], (uuid, name) -> Tasks.db(plugin, db, () -> new Object[] {mod.history(uuid), store.history(uuid)}, rows -> {
            if (rows == null) {
                Msg.err(sender, "Could not read the history. See the console.");
                return;
            }
            long now = Instant.now().getEpochSecond();
            @SuppressWarnings("unchecked") List<Punishment> punishments = (List<Punishment>) rows[0];
            @SuppressWarnings("unchecked") List<Sanction> sanctions = (List<Sanction>) rows[1];
            if (punishments.isEmpty() && sanctions.isEmpty()) {
                Msg.info(sender, name + " has a clean record.");
                return;
            }
            Msg.info(sender, "Record of " + name + ":");
            for (Sanction s : sanctions) Msg.raw(sender, "\u00a77- \u00a7f" + s.line(now));
            for (String line : ModView.history(name, punishments, now)) Msg.raw(sender, "\u00a77" + line);
        }));
    }

    /** Hierarchy and exemption, checked at the moment of acting. */
    private boolean allowed(CommandSender sender, UUID target, String targetName) {
        boolean console = !(sender instanceof Player);
        boolean self = sender instanceof Player p && p.getUniqueId().equals(target);
        Player online = Bukkit.getPlayer(target);
        if (online != null && !console && online.hasPermission(ModCommands.EXEMPT_PERMISSION)) {
            Msg.err(sender, targetName + " cannot be punished (exempt).");
            return false;
        }
        int actorLevel = StaffRules.level(sender::hasPermission);
        int targetLevel = online == null ? 0 : StaffRules.level(online::hasPermission);
        if (!StaffRules.outranks(console, self, actorLevel, targetLevel)) {
            Msg.err(sender, self ? "You can't do that to yourself." : targetName + " has the same or a higher staff level than you.");
            return false;
        }
        return true;
    }

    private void resolve(CommandSender sender, String name, BiConsumer<UUID, String> then) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            then.accept(online.getUniqueId(), online.getName());
            return;
        }
        Tasks.db(plugin, db, () -> directory.find(name), known -> {
            if (known == null) Msg.err(sender, "I don't know a player called " + name + " (they must have joined this server once).");
            else then.accept(known.uuid(), known.name());
        });
    }

    private static void staffNotice(CommandSender sender, String line) {
        Msg.ok(sender, line);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff != sender && staff.hasPermission("minecord.ban")) Msg.info(staff, line);
        }
        if (sender instanceof Player) Bukkit.getLogger().info("[Minecord] " + line);
    }

    /** Refuses a banned player before they load in. Runs on an async thread, so the blocking read is allowed. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        long now = Instant.now().getEpochSecond();
        try {
            Sanction ban = store.activeBan(event.getUniqueId(), now);
            if (ban != null) event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, ban.joinMessage(now));
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Could not check bans for " + event.getName() + ": " + e.getMessage());
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 2 && command.getName().equalsIgnoreCase("tempban")) {
            return List.of("30m", "1h", "12h", "1d", "7d", "30d");
        }
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(p.getName());
        return out;
    }
}
