package com.mcserver.discordbot.game.bounty;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * The {@code bounties} module: {@code /bounty set <player> <amount>} puts money on a player's head (held in escrow),
 * {@code /bounty list}, {@code /bounty check <player>} and {@code /bounty cancel <player>} (refunds your own). When a
 * player kills the target, every open bounty on them is paid to the killer. The death listener is the module.
 */
public final class BountyModule implements CommandExecutor, TabCompleter, Listener {

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final BountyStore store;
    private final PlayerDirectory directory;
    private final com.mcserver.discordbot.game.progress.Progression progression;

    public BountyModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, BountyStore store, PlayerDirectory directory,
                        com.mcserver.discordbot.game.progress.Progression progression) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
        this.directory = directory;
        this.progression = progression;
    }

    private String fmt(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "set", "place" -> set(sender, args);
            case "list", "top" -> list(sender);
            case "check" -> check(sender, args);
            case "cancel" -> cancel(sender, args);
            default -> Msg.info(sender, "Usage: /bounty set <player> <amount> | list | check <player> | cancel <player>");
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
            if (known == null) Msg.err(sender, "I don't know a player called " + name + ".");
            else then.accept(known.uuid(), known.name());
        });
    }

    private void set(CommandSender sender, String[] args) {
        if (!(sender instanceof Player setter)) {
            Msg.err(sender, "Only players can place bounties.");
            return;
        }
        if (!sender.hasPermission("minecord.bounty.set")) {
            Msg.err(sender, "You don't have permission to place bounties.");
            return;
        }
        if (args.length != 3) {
            Msg.info(sender, "Usage: /bounty set <player> <amount>");
            return;
        }
        OptionalLong parsed = Money.parse(args[2]);
        long min = Math.max(1, settings.getInt("bounties.min-amount") * 100);
        if (parsed.isEmpty() || parsed.getAsLong() < min) {
            Msg.err(sender, "A bounty must be at least " + fmt(min) + ".");
            return;
        }
        long cents = parsed.getAsLong();
        resolve(sender, args[1], (target, name) -> {
            if (target.equals(setter.getUniqueId())) {
                Msg.err(sender, "You can't put a bounty on yourself.");
                return;
            }
            Player online = Bukkit.getPlayer(target);
            if (online != null && online.hasPermission("minecord.bounty.exempt")) {
                Msg.err(sender, name + " can't have a bounty.");
                return;
            }
            Tasks.db(plugin, db, () -> store.place(setter.getUniqueId(), setter.getName(), target, name, cents, now()), result -> {
                if (result == null) {
                    Msg.err(sender, "Could not place the bounty (database error). Nothing was taken.");
                    return;
                }
                if (!result.ok()) {
                    Msg.err(sender, "You only have " + fmt(Math.max(0, result.balanceAfter())) + ".");
                    return;
                }
                Msg.ok(sender, "Placed a " + fmt(cents) + " bounty on " + name + ". You have " + fmt(result.balanceAfter()) + " left.");
                if (settings.getBoolean("bounties.announce")) {
                    announce("§6[Bounty] §f" + setter.getName() + " §7put §a" + fmt(cents) + " §7on §f" + name + "§7's head.");
                }
            });
        });
    }

    private void list(CommandSender sender) {
        Tasks.db(plugin, db, () -> store.top(10), rows -> {
            if (rows == null) {
                Msg.err(sender, "Could not load the bounties.");
                return;
            }
            if (rows.isEmpty()) {
                Msg.info(sender, "There are no open bounties.");
                return;
            }
            sender.sendMessage("§8§m      §r §6Open bounties §8§m      ");
            int rank = 0;
            for (BountyStore.Total t : rows) {
                sender.sendMessage("§7" + (++rank) + ". §f" + t.name() + " §8- §a" + fmt(t.amount()) + " §8(" + t.count() + ")");
            }
        });
    }

    private void check(CommandSender sender, String[] args) {
        if (args.length != 2) {
            Msg.info(sender, "Usage: /bounty check <player>");
            return;
        }
        resolve(sender, args[1], (target, name) -> Tasks.db(plugin, db, () -> store.total(target), t -> {
            if (t == null) Msg.err(sender, "Could not load that bounty.");
            else if (t.count() == 0) Msg.info(sender, name + " has no bounty.");
            else Msg.info(sender, name + " has " + fmt(t.amount()) + " on their head (" + t.count() + " bounties).");
        }));
    }

    private void cancel(CommandSender sender, String[] args) {
        if (!(sender instanceof Player setter)) {
            Msg.err(sender, "Only players can cancel their bounties.");
            return;
        }
        if (args.length != 2) {
            Msg.info(sender, "Usage: /bounty cancel <player>");
            return;
        }
        resolve(sender, args[1], (target, name) -> Tasks.db(plugin, db, () -> store.cancel(setter.getUniqueId(), target, now()), r -> {
            if (r == null) Msg.err(sender, "Could not cancel (database error). Nothing changed.");
            else if (r.status() == BountyStore.Status.NONE) Msg.err(sender, "You have no open bounty on " + name + ".");
            else if (!r.ok()) Msg.err(sender, "Your balance is full, so the bounty stays open.");
            else Msg.ok(sender, "Cancelled your bounty on " + name + "; " + fmt(r.amount()) + " refunded.");
        }));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;
        if (!killer.hasPermission("minecord.bounty.claim")) return;
        UUID victimId = victim.getUniqueId();
        UUID killerId = killer.getUniqueId();
        String victimName = victim.getName();
        String killerName = killer.getName();
        Tasks.db(plugin, db, () -> {
            BountyStore.Result claimed = store.claim(victimId, killerId, now());
            if (claimed.ok()) progression.add(killerId, com.mcserver.discordbot.game.progress.Counters.BOUNTIES, 1);
            return claimed;
        }, r -> {
            if (r == null || r.status() == BountyStore.Status.NONE) return;
            Player k = Bukkit.getPlayer(killerId);
            if (!r.ok()) {
                if (k != null) Msg.err(k, "Your balance is full, so the bounty on " + victimName + " stays open.");
                return;
            }
            if (settings.getBoolean("bounties.announce")) {
                announce("§6[Bounty] §f" + killerName + " §7claimed §a" + fmt(r.amount()) + " §7for killing §f" + victimName + "§7.");
            } else if (k != null) {
                Msg.ok(k, "You claimed " + fmt(r.amount()) + " in bounties on " + victimName + ".");
            }
        });
    }

    private static void announce(String legacy) {
        for (Player p : Bukkit.getOnlinePlayers()) p.sendMessage(legacy);
        Bukkit.getConsoleSender().sendMessage(legacy);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) out.addAll(List.of("set", "list", "check", "cancel"));
        else if (args.length == 2) for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(prefix));
        return out;
    }
}
