package com.mcserver.discordbot.game.settings;

import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.SettingDefinition;
import com.mcserver.discordbot.settings.SettingException;
import com.mcserver.discordbot.settings.SettingType;
import com.mcserver.discordbot.settings.SettingsAdmin;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * {@code /settings}: the menu for players; {@code list}, {@code set} and {@code reset} for exact values, the
 * console and text settings. The permission {@code minecord.settings} is enforced by plugin.yml; the command
 * itself is not a module, so it can never be switched off from inside.
 */
public final class SettingsCommand implements CommandExecutor, TabCompleter {

    private final SettingsAdmin admin;
    private final SettingsMenus menus;

    public SettingsCommand(SettingsAdmin admin, SettingsMenus menus) {
        this.admin = admin;
        this.menus = menus;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(SettingsMenus.PERMISSION)) {
            Msg.raw(sender, "§cYou don't have permission.");
            return true;
        }
        String actor = sender instanceof Player p ? p.getName() : "console";
        if (args.length == 0) {
            if (sender instanceof Player player) menus.openRoot(player);
            else sendList(sender, null);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "list" -> sendList(sender, args.length > 1 ? args[1] : null);
            case "set" -> {
                if (args.length < 3) usage(sender);
                else reply(sender, admin.set(args[1].toLowerCase(Locale.ROOT), String.join(" ", Arrays.copyOfRange(args, 2, args.length)), actor));
            }
            case "reset" -> {
                if (args.length != 2) usage(sender);
                else reply(sender, admin.reset(args[1].toLowerCase(Locale.ROOT), actor));
            }
            default -> usage(sender);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(SettingsMenus.PERMISSION)) return List.of();
        if (args.length == 1) return matching(List.of("list", "set", "reset"), args[0]);
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            if (sub.equals("list")) return matching(admin.moduleIds(), args[1]);
            if (sub.equals("set") || sub.equals("reset")) return matching(admin.settingKeys(), args[1]);
        }
        if (args.length == 3 && sub.equals("set")) {
            SettingDefinition def = admin.definition(args[1].toLowerCase(Locale.ROOT));
            if (def != null && def.type() == SettingType.BOOLEAN) return matching(List.of("on", "off"), args[2]);
        }
        return List.of();
    }

    private void sendList(CommandSender sender, String moduleId) {
        try {
            Msg.raw(sender, "§6Minecord settings");
            for (String line : admin.describe(moduleId)) Msg.raw(sender, "§e" + line);
        } catch (SettingException e) {
            Msg.raw(sender, "§c" + e.getMessage());
        }
    }

    private static void reply(CommandSender sender, ModuleManager.Result result) {
        Msg.raw(sender, (result.ok() ? "§a" : "§c") + result.message());
    }

    private static void usage(CommandSender sender) {
        Msg.raw(sender, "§e/settings §7- open the menu");
        Msg.raw(sender, "§e/settings list [module] §7- show values");
        Msg.raw(sender, "§e/settings set <key> <value> §7- change one (on/off, a number, or text)");
        Msg.raw(sender, "§e/settings reset <key> §7- back to config.yml or the default");
    }

    private static List<String> matching(List<String> options, String typed) {
        String prefix = typed.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String option : options) if (option.startsWith(prefix)) out.add(option);
        return out;
    }
}
