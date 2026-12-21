package com.mcserver.discordbot.game.trade;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;

/** /trade <player> | accept [player] | deny [player] | cancel | money <amount>. */
public final class TradeCommand implements CommandExecutor, TabCompleter {

    private final GameConfig config;
    private final TradeManager manager;

    public TradeCommand(GameConfig config, TradeManager manager) {
        this.config = config;
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can trade.");
            return true;
        }
        if (!config.tradeEnabled()) {
            Msg.err(player, "Trading is turned off on this server.");
            return true;
        }
        if (args.length == 0) {
            Msg.err(player, "Usage: /trade <player> | accept | deny | cancel | money <amount>");
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "accept" -> manager.accept(player, args.length > 1 ? args[1] : null);
            case "deny" -> manager.deny(player, args.length > 1 ? args[1] : null);
            case "cancel" -> manager.cancelCommand(player);
            case "money" -> {
                if (args.length < 2) {
                    Msg.err(player, "Usage: /trade money <amount>  (0 removes your offer). In the window, the red and green buttons do the same.");
                    return true;
                }
                OptionalLong cents = args[1].matches("0+(\\.0+)?") ? OptionalLong.of(0) : Money.parse(args[1]);
                if (cents.isEmpty()) Msg.err(player, "That isn't a valid amount.");
                else manager.setMoney(player, cents.getAsLong());
            }
            default -> {
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) Msg.err(player, args[0] + " is not online.");
                else manager.invite(player, target);
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>(List.of("accept", "deny", "cancel", "money"));
        for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(prefix));
        return out;
    }
}
