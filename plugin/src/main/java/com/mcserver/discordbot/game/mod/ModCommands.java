package com.mcserver.discordbot.game.mod;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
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
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * {@code /mute <player> [length] [reason...]}, {@code /unmute <player>}, {@code /warn <player> [reason...]},
 * {@code /punishments <player>}, {@code /punishments revoke <id>}, {@code /freeze <player>} and
 * {@code /unfreeze <player>}. Reading the arguments is
 * {@link PunishRules}, what happens to the player is {@link ModService}; this class only finds the player, runs
 * the blocking database work off the main thread and tells people what happened.
 *
 * <p>A target is found among the players online, then in the last-known-name table, so an offline player can be
 * muted and the mute is waiting when they log in. A player who is offline cannot be checked for
 * {@value #EXEMPT_PERMISSION} (no permission plugin can be asked about them from here), so only an online target is
 * ever exempt.
 */
public final class ModCommands implements CommandExecutor, TabCompleter {

    public static final String EXEMPT_PERMISSION = "minecord.mod.exempt";
    /** Staff with this permission also see every mute that is issued. */
    public static final String MUTE_PERMISSION = "minecord.mute";
    /** Staff with this permission also see every warning that is issued. */
    public static final String WARN_PERMISSION = "minecord.warn";
    /** Staff with this permission also see every freeze that starts or ends. */
    public static final String FREEZE_PERMISSION = "minecord.freeze";
    /** Needed on top of {@code minecord.punishments} to lift a mute or warning by its number. */
    public static final String REVOKE_PERMISSION = "minecord.punishments.revoke";

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final ModService mod;
    private final PlayerDirectory directory;

    public ModCommands(Plugin plugin, Database db, GameConfig config, ModService mod, PlayerDirectory directory) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.mod = mod;
        this.directory = directory;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!config.moderationEnabled()) {
            Msg.err(sender, "Moderation is turned off on this server.");
            return true;
        }
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "unmute" -> unmute(sender, args);
            case "warn" -> warn(sender, args);
            case "punishments" -> punishments(sender, args);
            case "freeze" -> freeze(sender, args);
            case "unfreeze" -> unfreeze(sender, args);
            default -> mute(sender, args);
        }
        return true;
    }

    // ---- /mute -----------------------------------------------------------------------------------------------

    private void mute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            Msg.info(sender, "Usage: /mute <player> [length] [reason...]  (length: 30m, 12h, 7d, 1w or perm)");
            return;
        }
        String[] rest = java.util.Arrays.copyOfRange(args, 1, args.length);
        PunishRules.MuteArgs parsed = PunishRules.parseMute(rest, config.defaultMuteSeconds());
        if (!parsed.ok()) {
            Msg.err(sender, parsed.error());
            return;
        }
        ModService.Who actor = actorOf(sender);
        resolve(sender, args[0], (uuid, name) -> {
            // The permission can only be asked about someone who is online, and only on the main thread, which this is.
            Player online = Bukkit.getPlayer(uuid);
            boolean exempt = online != null && online.hasPermission(EXEMPT_PERMISSION);
            ModService.Who target = ModService.Who.player(uuid, name);
            Tasks.db(plugin, db, () -> mod.mute(target, actor, exempt, parsed.seconds(), parsed.reason()), issue -> {
                if (issue == null) {
                    Msg.err(sender, "Could not save the mute - nothing was changed. See the console.");
                } else if (!issue.ok()) {
                    Msg.err(sender, issue.denial().message(name));
                } else {
                    announceMute(sender, issue.punishment(), uuid);
                }
            });
        });
    }

    private void announceMute(CommandSender sender, Punishment mute, UUID target) {
        long now = Instant.now().getEpochSecond();
        String line = ModView.staffLine(mute, now);
        Msg.ok(sender, line);
        if (!(sender instanceof org.bukkit.command.ConsoleCommandSender)) plugin.getLogger().info(line);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff == sender || staff.getUniqueId().equals(target) || !staff.hasPermission(MUTE_PERMISSION)) continue;
            Msg.info(staff, line);
        }
        Player muted = Bukkit.getPlayer(target);
        if (muted != null) Msg.err(muted, ModView.muteNotice(mute, now));
    }

    // ---- /unmute ---------------------------------------------------------------------------------------------

    private void unmute(CommandSender sender, String[] args) {
        if (args.length != 1) {
            Msg.info(sender, "Usage: /unmute <player>");
            return;
        }
        String by = actorOf(sender).name();
        resolve(sender, args[0], (uuid, name) ->
                Tasks.db(plugin, db, () -> mod.unmute(uuid, by), lifted -> {
                    if (lifted == null) {
                        Msg.err(sender, "Could not lift the mute - nothing was changed. See the console.");
                    } else if (lifted.isEmpty()) {
                        Msg.info(sender, name + " is not muted.");
                    } else {
                        String line = by + " unmuted " + name + (lifted.size() > 1 ? " (" + lifted.size() + " mutes lifted)" : "");
                        Msg.ok(sender, line);
                        if (!(sender instanceof org.bukkit.command.ConsoleCommandSender)) plugin.getLogger().info(line);
                        Player back = Bukkit.getPlayer(uuid);
                        if (back != null) Msg.ok(back, "Your mute was lifted. You can chat again.");
                    }
                }));
    }

    // ---- /warn -----------------------------------------------------------------------------------------------

    private void warn(CommandSender sender, String[] args) {
        if (args.length == 0) {
            Msg.info(sender, "Usage: /warn <player> [reason...]");
            return;
        }
        PunishRules.Reason reason = PunishRules.reasonFrom(args, 1);
        if (!reason.ok()) {
            Msg.err(sender, reason.error());
            return;
        }
        ModService.Who actor = actorOf(sender);
        resolve(sender, args[0], (uuid, name) -> {
            Player online = Bukkit.getPlayer(uuid);
            boolean exempt = online != null && online.hasPermission(EXEMPT_PERMISSION);
            ModService.Who target = ModService.Who.player(uuid, name);
            Tasks.db(plugin, db, () -> mod.warn(target, actor, exempt, reason.text()), issue -> {
                if (issue == null) {
                    Msg.err(sender, "Could not save the warning - nothing was changed. See the console.");
                } else if (!issue.ok()) {
                    Msg.err(sender, issue.denial().message(name));
                } else {
                    announceWarn(sender, issue, uuid);
                }
            });
        });
    }

    private void announceWarn(CommandSender sender, ModService.Issue issue, UUID target) {
        Punishment warn = issue.punishment();
        String line = ModView.staffLine(warn, Instant.now().getEpochSecond())
                + " (" + issue.activeWarnings() + (issue.activeWarnings() == 1 ? " warning" : " warnings") + " on record)";
        Msg.ok(sender, line);
        if (!(sender instanceof org.bukkit.command.ConsoleCommandSender)) plugin.getLogger().info(line);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff == sender || staff.getUniqueId().equals(target) || !staff.hasPermission(WARN_PERMISSION)) continue;
            Msg.info(staff, line);
        }
        Player warned = Bukkit.getPlayer(target);
        if (warned != null) Msg.err(warned, ModView.warnNotice(warn, issue.activeWarnings()));
    }

    // ---- /freeze, /unfreeze ----------------------------------------------------------------------------------

    /**
     * A freeze is memory only and needs no database, so it all happens on the main thread. Only a player who is online
     * can be frozen: a freeze stops what someone is doing right now, and nobody is doing anything while offline.
     */
    private void freeze(CommandSender sender, String[] args) {
        if (args.length != 1) {
            Msg.info(sender, "Usage: /freeze <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            Msg.err(sender, args[0] + " is not online. Only a player who is online can be frozen.");
            return;
        }
        ModService.Who actor = actorOf(sender);
        boolean exempt = target.hasPermission(EXEMPT_PERMISSION);
        ModService.Freeze result = mod.freeze(ModService.Who.player(target.getUniqueId(), target.getName()), actor, exempt);
        if (!result.ok()) {
            Msg.err(sender, result.denial().message(target.getName()));
        } else if (!result.changed()) {
            Msg.info(sender, target.getName() + " is already frozen.");
        } else {
            String line = ModView.freezeLine(actor.name(), target.getName());
            Msg.ok(sender, line);
            tellStaff(sender, target.getUniqueId(), FREEZE_PERMISSION, line);
            Msg.err(target, ModView.freezeNotice(actor.name()));
        }
    }

    /** The target is found online first, then in the last-known-name table, so a frozen player who logged out can be freed. */
    private void unfreeze(CommandSender sender, String[] args) {
        if (args.length != 1) {
            Msg.info(sender, "Usage: /unfreeze <player>");
            return;
        }
        String by = actorOf(sender).name();
        resolve(sender, args[0], (uuid, name) -> {
            if (!mod.unfreeze(uuid)) {
                Msg.info(sender, name + " is not frozen.");
                return;
            }
            String line = ModView.unfreezeLine(by, name);
            Msg.ok(sender, line);
            tellStaff(sender, uuid, FREEZE_PERMISSION, line);
            Player freed = Bukkit.getPlayer(uuid);
            if (freed != null) Msg.ok(freed, ModView.unfreezeNotice());
        });
    }

    /** Logs a line (unless the console did it) and tells every other online staff member who holds the permission. */
    private void tellStaff(CommandSender sender, UUID target, String permission, String line) {
        if (!(sender instanceof org.bukkit.command.ConsoleCommandSender)) plugin.getLogger().info(line);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff == sender || staff.getUniqueId().equals(target) || !staff.hasPermission(permission)) continue;
            Msg.info(staff, line);
        }
    }

    // ---- /punishments ----------------------------------------------------------------------------------------

    /** {@code /punishments <player>} shows the record; {@code /punishments revoke <id>} lifts one row. */
    private void punishments(CommandSender sender, String[] args) {
        // Two words starting with "revoke" is the subcommand; one word is always a player (even one named "revoke").
        if (args.length == 2 && args[0].equalsIgnoreCase("revoke")) {
            revoke(sender, args[1]);
            return;
        }
        if (args.length != 1) {
            String revoke = sender.hasPermission(REVOKE_PERMISSION) ? " | /punishments revoke <id>" : "";
            Msg.info(sender, "Usage: /punishments <player>" + revoke);
            return;
        }
        resolve(sender, args[0], (uuid, name) ->
                Tasks.db(plugin, db, () -> mod.history(uuid), all -> {
                    if (all == null) {
                        Msg.err(sender, "Could not read the record. See the console.");
                        return;
                    }
                    for (String line : ModView.history(name, all, Instant.now().getEpochSecond())) Msg.info(sender, line);
                }));
    }

    private void revoke(CommandSender sender, String rawId) {
        if (!sender.hasPermission(REVOKE_PERMISSION)) {
            Msg.err(sender, "You may not revoke punishments.");
            return;
        }
        java.util.OptionalLong id = PunishRules.parseId(rawId);
        if (id.isEmpty()) {
            Msg.err(sender, "\"" + rawId + "\" is not a punishment number. Use the number shown by /punishments, like #12.");
            return;
        }
        String by = actorOf(sender).name();
        Tasks.db(plugin, db, () -> mod.revoke(id.getAsLong(), by), lifted -> {
            if (lifted == null) {
                Msg.err(sender, "Could not revoke it - nothing was changed. See the console.");
            } else if (lifted.isEmpty()) {
                Msg.info(sender, ModView.nothingToRevoke(id.getAsLong()));
            } else {
                Punishment p = lifted.get();
                String line = ModView.revokeLine(p, by);
                Msg.ok(sender, line);
                if (!(sender instanceof org.bukkit.command.ConsoleCommandSender)) plugin.getLogger().info(line);
                Player target = Bukkit.getPlayer(p.target());
                if (target != null) Msg.info(target, ModView.revokeNotice(p, mod.cachedWarnings(p.target())));
            }
        });
    }

    // ---- shared ----------------------------------------------------------------------------------------------

    private static ModService.Who actorOf(CommandSender sender) {
        return sender instanceof Player p ? ModService.Who.player(p.getUniqueId(), p.getName()) : ModService.Who.console();
    }

    /** Online first, then the last-known-name table (a disk read, so off the main thread). Answers on the main thread. */
    private void resolve(CommandSender sender, String name, BiConsumer<UUID, String> then) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            then.accept(online.getUniqueId(), online.getName());
            return;
        }
        Tasks.db(plugin, db, () -> directory.find(name), known -> {
            if (known == null) {
                Msg.err(sender, "I don't know a player called " + name + " (they must have joined this server once).");
                return;
            }
            then.accept(known.uuid(), known.name());
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            String name = command.getName();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) continue;
                // /freeze offers players who are not frozen yet, /unfreeze those who are; the rest offer everyone.
                if (name.equalsIgnoreCase("freeze") && mod.isFrozen(p.getUniqueId())) continue;
                if (name.equalsIgnoreCase("unfreeze") && !mod.isFrozen(p.getUniqueId())) continue;
                out.add(p.getName());
            }
            if (command.getName().equalsIgnoreCase("punishments") && sender.hasPermission(REVOKE_PERMISSION)
                    && "revoke".startsWith(prefix)) {
                out.add("revoke");
            }
            return out;
        }
        if (args.length == 2 && command.getName().equalsIgnoreCase("mute")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (String length : List.of("30m", "1h", "12h", "1d", "7d", "perm")) {
                if (length.startsWith(prefix)) out.add(length);
            }
            return out;
        }
        return List.of();
    }
}
