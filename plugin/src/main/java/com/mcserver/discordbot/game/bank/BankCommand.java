package com.mcserver.discordbot.game.bank;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.function.Supplier;

/**
 * The {@code bank} module: {@code /bank} shows wallet and bank, {@code /bank deposit|withdraw <amount|all>} moves money,
 * {@code /bank top} lists the biggest savers. Money in the bank earns daily interest (UTC days).
 */
public final class BankCommand implements CommandExecutor, TabCompleter {

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final BankStore store;

    public BankCommand(Plugin plugin, Database db, GameConfig config, SettingsService settings, BankStore store) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
    }

    private String fmt(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    private BankStore.Rates rates() {
        long bp = settings.getBoolean("bank.interest") ? settings.getInt("bank.interest-basis-points") : 0;
        return new BankStore.Rates(bp, settings.getInt("bank.interest-cap") * 100, Math.min(Money.MAX_CENTS, settings.getInt("bank.max-balance") * 100));
    }

    private static long today() {
        return LocalDate.now(ZoneOffset.UTC).toEpochDay();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "balance" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("top")) {
            top(sender);
            return true;
        }
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have a bank account. Try /bank top.");
            return true;
        }
        BankStore.Rates rates = rates();
        long today = today();
        switch (sub) {
            case "balance", "info" -> run(sender, () -> store.balance(player.getUniqueId(), today, rates), r -> {
                Msg.info(sender, "Wallet: §a" + fmt(r.wallet()) + "§7  Bank: §a" + fmt(r.bank()));
                if (rates.basisPoints() > 0) {
                    Msg.info(sender, "Interest: " + rates.basisPoints() / 100.0 + "% a day on up to " + fmt(rates.capCents()) + ".");
                }
            });
            case "deposit", "withdraw" -> {
                if (args.length != 2) {
                    Msg.info(sender, "Usage: /bank " + sub + " <amount|all>");
                    return true;
                }
                boolean all = args[1].equalsIgnoreCase("all");
                OptionalLong parsed = all ? OptionalLong.empty() : Money.parse(args[1]);
                if (!all && parsed.isEmpty()) {
                    Msg.err(sender, "That isn't a valid amount.");
                    return true;
                }
                boolean in = sub.equals("deposit");
                run(sender, () -> {
                    long amount = parsed.isPresent() ? parsed.getAsLong() : allOf(player, in, today, rates);
                    if (amount <= 0) return new BankStore.Result(BankStore.Status.INSUFFICIENT_FUNDS, -1, -1, 0);
                    return in ? store.deposit(player.getUniqueId(), amount, today, rates) : store.withdraw(player.getUniqueId(), amount, today, rates);
                }, r -> Msg.ok(sender, (in ? "Deposited. " : "Withdrew. ") + "Wallet: " + fmt(r.wallet()) + ", bank: " + fmt(r.bank()) + "."));
            }
            default -> Msg.info(sender, "Usage: /bank [deposit|withdraw <amount|all>] | /bank top");
        }
        return true;
    }

    /** "all": the whole wallet (deposit) or the whole bank (withdraw). Database thread. */
    private long allOf(Player player, boolean deposit, long today, BankStore.Rates rates) {
        BankStore.Result now = store.balance(player.getUniqueId(), today, rates);
        return deposit ? now.wallet() : now.bank();
    }

    private void run(CommandSender sender, Supplier<BankStore.Result> work, java.util.function.Consumer<BankStore.Result> ok) {
        Tasks.db(plugin, db, work, r -> {
            if (r == null) {
                Msg.err(sender, "The bank could not be reached (database error). Nothing changed.");
                return;
            }
            if (r.interest() > 0) Msg.ok(sender, "Interest paid into your bank: " + fmt(r.interest()) + ".");
            switch (r.status()) {
                case OK -> ok.accept(r);
                case INSUFFICIENT_FUNDS -> Msg.err(sender, "You don't have that much there.");
                case FULL -> Msg.err(sender, "That would go over the account limit.");
            }
        });
    }

    private void top(CommandSender sender) {
        Tasks.db(plugin, db, () -> store.top(10), rows -> {
            if (rows == null || rows.isEmpty()) {
                Msg.info(sender, rows == null ? "Could not load the savers." : "Nobody has money in the bank yet.");
                return;
            }
            sender.sendMessage("§8§m      §r §bBiggest savers §8§m      ");
            int rank = 0;
            for (BankStore.TopEntry e : rows) sender.sendMessage("§7" + (++rank) + ". §f" + e.name() + " §8- §a" + fmt(e.balance()));
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            return List.of("deposit", "withdraw", "top").stream().filter(s -> s.startsWith(p)).toList();
        }
        return args.length == 2 ? List.of("all") : List.of();
    }
}
