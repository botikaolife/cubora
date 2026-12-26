package com.mcserver.discordbot.game.settings;

import com.mcserver.discordbot.cross.DiscordSettings;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.SettingDefinition;
import com.mcserver.discordbot.settings.SettingException;
import com.mcserver.discordbot.settings.SettingType;
import com.mcserver.discordbot.settings.SettingsAdmin;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * {@code /settings}: the menu for players; {@code list}, {@code set} and {@code reset} for exact values, the
 * console and text settings; {@code discord} for the settings of a Discord server, which the launcher uses too. The permission {@code cubora.settings} is enforced by plugin.yml; the command
 * itself is not a module, so it can never be switched off from inside.
 */
public final class SettingsCommand implements CommandExecutor, TabCompleter {

    /** The launcher reads these; docs/SETTINGS.md describes them. */
    private static final String JSON_ALL = "Cubora discord: ";
    private static final String JSON_SERVER = "Cubora discord server: ";
    private static final String JSON_SETUP = "Cubora discord setup: ";
    private static final String DONE = "Cubora discord done: ";
    private static final String FAILED = "Cubora discord failed: ";

    private final SettingsAdmin admin;
    private final SettingsMenus menus;
    private final Supplier<DiscordSettings> discord;
    private final SettingsMenus.Background background;

    /** @param discord gives null while the bot is not set up */
    public SettingsCommand(SettingsAdmin admin, SettingsMenus menus, Supplier<DiscordSettings> discord, SettingsMenus.Background background) {
        this.admin = admin;
        this.menus = menus;
        this.discord = discord;
        this.background = background;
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
            case "discord" -> discord(sender, args, actor);
            default -> usage(sender);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(SettingsMenus.PERMISSION)) return List.of();
        if (args.length == 1) return matching(List.of("list", "set", "reset", "discord"), args[0]);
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
            Msg.raw(sender, "§6Cubora settings");
            for (String line : admin.describe(moduleId)) Msg.raw(sender, "§e" + line);
        } catch (SettingException e) {
            Msg.raw(sender, "§c" + e.getMessage());
        }
    }

    // ---- /settings discord

    private void discord(CommandSender sender, String[] args, String actor) {
        if (args.length == 1 && sender instanceof Player player) {
            menus.openDiscord(player);
            return;
        }
        String sub = args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT);
        DiscordSettings now = discord.get();
        if (sub.equals("json") && args.length <= 3) {
            if (args.length == 2) sender.sendMessage(JSON_ALL + (now == null ? "{\"version\":1,\"connected\":false,\"servers\":[]}" : now.json()));
            else background.run(() -> now == null ? null : now.json(args[2]), found -> {
                if (found == null) answer(sender, new ModuleManager.Result(false, "The bot is not connected to that Discord server."));
                else sender.sendMessage(JSON_SERVER + found);
            });
        } else if (sub.equals("set") && args.length >= 4) {
            String text = String.join(" ", Arrays.copyOfRange(args, 4, args.length));
            java.util.UUID who = sender instanceof Player p ? p.getUniqueId() : null;
            background.run(() -> now == null ? new ModuleManager.Result(false, "The Discord bot is not running.") : now.set(args[2], args[3], text, who, actor),
                    result -> answer(sender, result != null ? result : new ModuleManager.Result(false, "That did not work. See the server log.")));
        } else if (sub.equals("setup") && args.length >= 3) {
            background.run(() -> now == null ? null : now.setup(args[2], rest(args, 3)), found -> {
                if (found == null) answer(sender, new ModuleManager.Result(false, "The bot is not connected to that Discord server."));
                else sender.sendMessage(JSON_SETUP + found);
            });
        } else if (sub.equals("build")) {
            build(sender, args, actor, now);
        } else if (sub.equals("post") && args.length == 5) {
            java.util.UUID who = sender instanceof Player p ? p.getUniqueId() : null;
            work(sender, now, () -> now.post(args[2], args[3], args[4], who));
        } else if (sub.equals("address") && (args.length == 3 || args.length == 4) && sender instanceof ConsoleCommandSender) {
            work(sender, now, () -> {
                now.address(args[2], args.length == 4 ? args[3] : "");
                return new ModuleManager.Result(true, "Address passed on.");
            });
        } else usage(sender);
    }

    /** The launcher sends {@code build <server> <answers> [delete=id,id]}; in the game {@code build [confirm]} is enough. */
    private void build(CommandSender sender, String[] args, String actor, DiscordSettings now) {
        java.util.UUID who = sender instanceof Player p ? p.getUniqueId() : null;
        boolean confirm = args.length == 3 && args[2].equalsIgnoreCase("confirm");
        if (args.length == 2 || confirm) {
            work(sender, now, () -> {
                List<DiscordSettings.Server> servers = now.servers();
                if (servers == null || servers.isEmpty()) return new ModuleManager.Result(false, "The bot is in no Discord server.");
                if (servers.size() > 1) return new ModuleManager.Result(false, "The bot is in several Discord servers. Type /setup in the one you mean.");
                ModuleManager.Result result = now.buildFromGame(servers.get(0).id(), confirm, who, actor);
                return confirm || !result.ok() ? result : new ModuleManager.Result(true, result.message() + " Type /settings discord build confirm to do it.");
            });
            return;
        }
        String last = args[args.length - 1];
        List<String> delete = last.startsWith("delete=") ? List.of(last.substring("delete=".length()).split(",")) : List.of();
        String answers = rest(delete.isEmpty() ? args : Arrays.copyOf(args, args.length - 1), 3);
        work(sender, now, () -> now.build(args[2], answers, delete, who, actor));
    }

    private void work(CommandSender sender, DiscordSettings now, Supplier<ModuleManager.Result> work) {
        background.run(() -> now == null ? new ModuleManager.Result(false, "The Discord bot is not running.") : work.get(),
                result -> answer(sender, result != null ? result : new ModuleManager.Result(false, "That did not work. See the server log.")));
    }

    private static String rest(String[] args, int from) {
        return args.length <= from ? "" : String.join(" ", Arrays.copyOfRange(args, from, args.length));
    }

    /** One line the launcher understands on the console, an ordinary message in the game. */
    private static void answer(CommandSender to, ModuleManager.Result result) {
        if (to instanceof ConsoleCommandSender) to.sendMessage((result.ok() ? DONE : FAILED) + result.message());
        else reply(to, result);
    }

    private static void reply(CommandSender sender, ModuleManager.Result result) {
        Msg.raw(sender, (result.ok() ? "§a" : "§c") + result.message());
    }

    private static void usage(CommandSender sender) {
        Msg.raw(sender, "§e/settings §7- open the menu");
        Msg.raw(sender, "§e/settings list [module] §7- show values");
        Msg.raw(sender, "§e/settings set <key> <value> §7- change one (on/off, a number, or text)");
        Msg.raw(sender, "§e/settings reset <key> §7- back to config.yml or the default");
        Msg.raw(sender, "§e/settings discord §7- the settings of your Discord server");
        Msg.raw(sender, "§e/settings discord build §7- make the channels and roles there");
    }

    private static List<String> matching(List<String> options, String typed) {
        String prefix = typed.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String option : options) if (option.startsWith(prefix)) out.add(option);
        return out;
    }
}
