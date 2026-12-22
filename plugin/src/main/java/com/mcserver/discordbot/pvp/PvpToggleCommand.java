package com.mcserver.discordbot.pvp;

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

/**
 * In-game {@code /pvp [on|off] [player]}.
 *
 * <ul>
 *   <li>{@code /pvp} shows your setting; {@code /pvp on|off} changes it (subject to the toggle cooldown).</li>
 *   <li>{@code /pvp on|off <player>} sets an online player's PvP; needs {@code minecord.pvp.others}
 *       (ops by default), ignores the cooldown and works from the console too.</li>
 * </ul>
 */
public class PvpToggleCommand implements CommandExecutor, TabCompleter {

    public static final String PERM_OTHERS = "minecord.pvp.others";
    public static final String PERM_BYPASS_COOLDOWN = "minecord.pvp.bypass-cooldown";

    private final PvpStore store;
    private final PvpCooldown cooldown;

    public PvpToggleCommand(PvpStore store) {
        this(store, new PvpCooldown(0));
    }

    public PvpToggleCommand(PvpStore store, PvpCooldown cooldown) {
        this.store = store;
        this.cooldown = cooldown;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length >= 2) {
            return setForOther(sender, args[0], args[1]);
        }
        if (!(sender instanceof Player player)) {
            Msg.raw(sender, "Console usage: /pvp <on|off> <player>");
            return true;
        }
        if (args.length == 0) {
            boolean on = store.isEnabled(player.getUniqueId());
            Msg.raw(player, "§7PvP is currently " + (on ? "§aon" : "§coff") + "§7. Use §e/pvp on§7 or §e/pvp off§7.");
            return true;
        }
        String choice = args[0].toLowerCase(Locale.ROOT);
        if (!choice.equals("on") && !choice.equals("off")) {
            Msg.raw(player, "§cUsage: /pvp [on|off]");
            return true;
        }
        boolean enable = choice.equals("on");
        if (enable == store.isEnabled(player.getUniqueId())) {
            Msg.raw(player, "§7PvP is already " + (enable ? "§aon" : "§coff") + "§7.");
            return true;
        }
        long now = System.currentTimeMillis();
        if (!player.hasPermission(PERM_BYPASS_COOLDOWN)) {
            long wait = cooldown.remainingSeconds(player.getUniqueId(), now);
            if (wait > 0) {
                Msg.raw(player, "§c" + PvpRules.cooldownMessage(wait));
                return true;
            }
        }
        cooldown.markToggled(player.getUniqueId(), now);
        store.setEnabled(player.getUniqueId(), enable);
        Msg.raw(player, enable ? "§aPvP is now on." : "§cPvP is now off. Nobody can hurt you, and you can't hurt others.");
        return true;
    }

    private boolean setForOther(CommandSender sender, String choiceArg, String targetName) {
        if (!sender.hasPermission(PERM_OTHERS)) {
            Msg.raw(sender, "§cYou can't change other players' PvP.");
            return true;
        }
        String choice = choiceArg.toLowerCase(Locale.ROOT);
        if (!choice.equals("on") && !choice.equals("off")) {
            Msg.raw(sender, "§cUsage: /pvp <on|off> [player]");
            return true;
        }
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            Msg.raw(sender, "§c" + targetName + " is not online.");
            return true;
        }
        boolean enable = choice.equals("on");
        store.setEnabled(target.getUniqueId(), enable);
        cooldown.markToggled(target.getUniqueId(), System.currentTimeMillis());
        Msg.raw(sender, "§7PvP for §e" + target.getName() + "§7 is now " + (enable ? "§aon" : "§coff") + "§7.");
        if (!(sender instanceof Player self) || !self.getUniqueId().equals(target.getUniqueId())) {
            Msg.raw(target, enable ? "§aAn admin turned your PvP on." : "§cAn admin turned your PvP off.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            for (String option : List.of("on", "off")) {
                if (option.startsWith(args[0].toLowerCase(Locale.ROOT))) options.add(option);
            }
        } else if (args.length == 2 && sender.hasPermission(PERM_OTHERS)) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) {
                    options.add(online.getName());
                }
            }
        }
        return options;
    }
}
