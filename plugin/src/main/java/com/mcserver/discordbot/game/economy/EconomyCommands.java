package com.mcserver.discordbot.game.economy;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Money;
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
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.BiConsumer;

/** /balance, /pay, /baltop, /eco and the two history views (/transactions for yourself, /ecolog for staff). */
public final class EconomyCommands implements CommandExecutor, TabCompleter {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final EconomyService economy;
    private final PlayerDirectory directory;

    public EconomyCommands(Plugin plugin, Database db, GameConfig config, EconomyService economy, PlayerDirectory directory) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.economy = economy;
        this.directory = directory;
    }

    private String fmt(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!config.economyEnabled()) {
            Msg.err(sender, "The economy is turned off on this server.");
            return true;
        }
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "balance" -> balance(sender, args);
            case "pay" -> pay(sender, args);
            case "baltop" -> baltop(sender, args);
            case "eco" -> eco(sender, args);
            case "transactions" -> transactions(sender, args);
            case "ecolog" -> ecolog(sender, args);
            default -> { return false; }
        }
        return true;
    }

    /** Finds a player by name (online first, then the last-known-name table) and hands the result to {@code then} on the main thread. */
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

    private void balance(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player self)) {
                Msg.err(sender, "Usage: /balance <player>");
                return;
            }
            economy.balanceAsync(self.getUniqueId(), b -> {
                if (b == null) Msg.err(sender, "Could not read your balance - try again.");
                else Msg.info(sender, "Balance: §a" + fmt(b));
            });
            return;
        }
        if (!sender.hasPermission("minecord.balance.others")) {
            Msg.err(sender, "You can only check your own balance.");
            return;
        }
        resolve(sender, args[0], (uuid, name) -> economy.balanceAsync(uuid, b -> {
            if (b == null) Msg.err(sender, "Could not read that balance - try again.");
            else Msg.info(sender, name + "'s balance: §a" + fmt(b));
        }));
    }

    private void pay(CommandSender sender, String[] args) {
        if (!(sender instanceof Player payer)) {
            Msg.err(sender, "Only players can pay. Admins: /eco give <player> <amount>.");
            return;
        }
        if (args.length < 2) {
            Msg.err(sender, "Usage: /pay <player> <amount>");
            return;
        }
        OptionalLong parsed = Money.parse(args[1]);
        if (parsed.isEmpty()) {
            Msg.err(sender, "That isn't a valid amount. Use a positive number like 50, 12.50 or 2k.");
            return;
        }
        long cents = parsed.getAsLong();
        long minimum = Math.max(1, Math.round(config.decimal("economy.min-payment", 0.01) * 100));
        if (cents < minimum) {
            Msg.err(sender, "The minimum payment is " + fmt(minimum) + ".");
            return;
        }
        boolean requireOnline = config.bool("economy.pay-requires-online", false);
        if (requireOnline && Bukkit.getPlayerExact(args[0]) == null) {
            Msg.err(sender, "That player must be online to receive money.");
            return;
        }
        resolve(sender, args[0], (targetId, targetName) -> {
            if (targetId.equals(payer.getUniqueId())) {
                Msg.err(sender, "You can't pay yourself.");
                return;
            }
            Long cached = economy.balanceIfAvailable(payer.getUniqueId());
            if (cached != null && cached < cents) {
                Msg.err(sender, "You only have " + fmt(cached) + ".");
                return;
            }
            economy.payAsync(payer.getUniqueId(), targetId, cents, result -> {
                if (result == null) {
                    Msg.err(sender, "Payment failed (database error). Nothing was taken.");
                    return;
                }
                switch (result.status()) {
                    case OK -> {
                        Msg.ok(sender, "Paid " + fmt(cents) + " to " + targetName + ". You now have " + fmt(result.fromAfter()) + ".");
                        Player target = Bukkit.getPlayer(targetId);
                        if (target != null) Msg.ok(target, payer.getName() + " paid you " + fmt(cents) + ".");
                    }
                    case INSUFFICIENT_FUNDS -> Msg.err(sender, "You only have " + fmt(result.fromAfter()) + ".");
                    case RECEIVER_FULL -> Msg.err(sender, targetName + " can't hold that much money.");
                    default -> Msg.err(sender, "Payment failed.");
                }
            });
        });
    }

    private void baltop(CommandSender sender, String[] args) {
        int page = 1;
        if (args.length > 0) {
            try {
                page = Math.max(1, Integer.parseInt(args[0]));
            } catch (NumberFormatException e) {
                Msg.err(sender, "Usage: /baltop [page]");
                return;
            }
        }
        int perPage = 10;
        int pageFinal = page;
        economy.topAsync(page, perPage, top -> {
            if (top == null) {
                Msg.err(sender, "Could not load the leaderboard.");
                return;
            }
            if (top.entries().isEmpty()) {
                Msg.info(sender, "Nobody is on page " + pageFinal + ".");
                return;
            }
            sender.sendMessage("§8§m      §r §bRichest players §7(page " + pageFinal + ") §8§m      ");
            int rank = top.offset();
            for (EconomyStore.TopEntry entry : top.entries()) {
                rank++;
                sender.sendMessage("§7" + rank + ". §f" + entry.name() + " §8- §a" + fmt(entry.balance()));
            }
            sender.sendMessage("§7In circulation: §a" + fmt(top.circulating()) + " §7across " + top.accounts() + " accounts.");
        });
    }

    private void eco(CommandSender sender, String[] args) {
        if (!sender.hasPermission("minecord.eco")) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        if (args.length < 2) {
            Msg.err(sender, "Usage: /eco <give|take|set|reset> <player> [amount]");
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (!List.of("give", "take", "set", "reset").contains(action)) {
            Msg.err(sender, "Usage: /eco <give|take|set|reset> <player> [amount]");
            return;
        }
        long cents = 0;
        if (!action.equals("reset")) {
            if (args.length < 3) {
                Msg.err(sender, "Usage: /eco " + action + " <player> <amount>");
                return;
            }
            OptionalLong parsed = Money.parse(args[2]);
            if (parsed.isEmpty() && action.equals("set") && args[2].matches("0+(\\.0+)?")) parsed = OptionalLong.of(0);
            if (parsed.isEmpty()) {
                Msg.err(sender, "That isn't a valid amount.");
                return;
            }
            cents = parsed.getAsLong();
        }
        long amount = cents;
        String actor = sender instanceof Player p ? p.getUniqueId().toString() : "console";
        resolve(sender, args[1], (uuid, name) -> economy.adminAsync(uuid, action, amount, actor, result -> {
            if (result == null || !result.ok()) {
                Msg.err(sender, result != null && result.status() == EconomyStore.Status.RECEIVER_FULL
                        ? name + " can't hold that much money." : "That didn't work (nothing changed).");
                return;
            }
            Msg.ok(sender, "Done - " + name + " now has " + fmt(result.toAfter()) + ".");
        }));
    }

    private void transactions(CommandSender sender, String[] args) {
        if (!(sender instanceof Player self)) {
            Msg.err(sender, "Use /ecolog <player> from the console.");
            return;
        }
        int page = parsePage(args.length > 0 ? args[0] : null);
        showHistory(sender, self.getUniqueId(), self.getName(), page);
    }

    private void ecolog(CommandSender sender, String[] args) {
        if (!sender.hasPermission("minecord.eco.log")) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        if (args.length < 1) {
            Msg.err(sender, "Usage: /ecolog <player> [page]");
            return;
        }
        int page = parsePage(args.length > 1 ? args[1] : null);
        resolve(sender, args[0], (uuid, name) -> showHistory(sender, uuid, name, page));
    }

    private static int parsePage(String raw) {
        if (raw == null) return 1;
        try {
            return Math.max(1, Integer.parseInt(raw));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    private void showHistory(CommandSender sender, UUID uuid, String name, int page) {
        economy.historyAsync(uuid, page, 8, entries -> {
            if (entries == null) {
                Msg.err(sender, "Could not load the history.");
                return;
            }
            if (entries.isEmpty()) {
                Msg.info(sender, "No transactions on page " + page + ".");
                return;
            }
            sender.sendMessage("§8§m    §r §bTransactions: " + name + " §7(page " + page + ") §8§m    ");
            for (EconomyStore.LogEntry e : entries) {
                boolean incoming = e.toUuid().equals(uuid.toString());
                String sign = incoming ? "§a+" : "§c-";
                String other = incoming ? (e.fromUuid().isEmpty() ? "server" : e.fromName()) : (e.toUuid().isEmpty() ? "server" : e.toName());
                long balanceAfter = incoming ? e.toAfter() : e.fromAfter();
                sender.sendMessage("§7" + STAMP.format(Instant.ofEpochSecond(e.createdAt())) + " §8| " + sign + fmt(e.amount())
                        + " §7" + e.type().toLowerCase(Locale.ROOT) + " §8(" + other + ")"
                        + (balanceAfter >= 0 ? " §7-> " + fmt(balanceAfter) : ""));
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if (name.equals("eco") && args.length == 1) {
            out.addAll(List.of("give", "take", "set", "reset"));
        } else if ((name.equals("pay") && args.length == 1) || (name.equals("balance") && args.length == 1)
                || (name.equals("eco") && args.length == 2) || (name.equals("ecolog") && args.length == 1)) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        }
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(prefix));
        return out;
    }
}
