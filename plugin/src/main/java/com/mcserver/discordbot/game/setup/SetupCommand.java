package com.mcserver.discordbot.game.setup;

import com.mcserver.discordbot.settings.MinecraftSetup;
import com.mcserver.discordbot.settings.SettingException;
import com.mcserver.discordbot.settings.SetupPresets;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * {@code /setup}: the wizard menu for players; {@code status}, {@code presets}, {@code apply <preset>},
 * {@code module <module>} and {@code reset} as text for the console and for exact use. Permission {@code minecord.setup} (op) is enforced by
 * plugin.yml and checked again here. Like {@code /settings}, it is not a module and cannot be switched off.
 */
public final class SetupCommand implements CommandExecutor, TabCompleter {

    private final MinecraftSetup setup;
    private final SetupMenus menus;
    private final Function<String, String> configLookup;

    public SetupCommand(MinecraftSetup setup, SetupMenus menus, Function<String, String> configLookup) {
        this.setup = setup;
        this.menus = menus;
        this.configLookup = configLookup;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(SetupMenus.PERMISSION)) {
            sender.sendMessage("§cYou don't have permission.");
            return true;
        }
        String actor = sender instanceof Player p ? p.getName() : "console";
        if (args.length == 0) {
            if (sender instanceof Player player) menus.open(player);
            else sendStatus(sender);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "status" -> sendStatus(sender);
            case "presets" -> sendPresets(sender);
            case "apply" -> {
                if (args.length != 2) usage(sender);
                else apply(sender, args[1], actor);
            }
            case "module" -> {
                if (args.length != 2) usage(sender);
                else module(sender, args[1]);
            }
            case "reset" -> {
                try {
                    setup.clearState();
                    sender.sendMessage("§aSetup is marked as not done. Module settings were not changed.");
                } catch (SettingException e) {
                    sender.sendMessage("§c" + e.getMessage());
                }
            }
            default -> usage(sender);
        }
        return true;
    }

    private void apply(CommandSender sender, String presetId, String actor) {
        MinecraftSetup.Draft draft = setup.newDraft();
        try {
            setup.choose(draft, presetId);
        } catch (SettingException e) {
            sender.sendMessage("§c" + e.getMessage());
            return;
        }
        for (String problem : setup.dependencyProblems(draft)) sender.sendMessage("§e" + problem);
        MinecraftSetup.Outcome outcome = setup.apply(draft, actor);
        for (String line : outcome.changed()) sender.sendMessage("§a" + line);
        for (String line : outcome.failed()) sender.sendMessage("§c" + line);
        sender.sendMessage((outcome.completed() ? "§aSetup completed" : "§cSetup is not complete") + " (" + outcome.changed().size()
                + " changed, " + outcome.unchanged() + " already right, " + outcome.failed().size() + " failed).");
        if (outcome.warning() != null) sender.sendMessage("§e" + outcome.warning());
        if (!outcome.failed().isEmpty()) sender.sendMessage("§7Nothing was rolled back. Fix the cause or use /settings.");
    }

    private void module(CommandSender sender, String id) {
        MinecraftSetup.Line line = setup.line(setup.newDraft(), id);
        ModuleGuide.Guide guide = ModuleGuide.find(id);
        if (line == null || guide == null) {
            sender.sendMessage("§cUnknown module: " + id + ". Modules: " + String.join(", ", setup.moduleIdList()) + ".");
            return;
        }
        List<String> lines = ModuleGuide.text(line.module().displayName(), line.current(), guide, configLookup);
        sender.sendMessage("§6" + lines.get(0));
        for (int i = 1; i < lines.size(); i++) sender.sendMessage("§7" + lines.get(i));
    }

    private void sendStatus(CommandSender sender) {
        MinecraftSetup.Status status = setup.status();
        sender.sendMessage("§6Minecord setup");
        sender.sendMessage(status.completed()
                ? "§aCompleted (" + status.preset() + ") by " + status.by() + " on "
                        + (status.at() > 0 ? Instant.ofEpochMilli(status.at()).toString().substring(0, 10) : "an unknown date") + "."
                : "§eNot completed yet. Players open the wizard with /setup; the console can use /setup apply <preset>.");
        for (MinecraftSetup.Line line : setup.preview(setup.newDraft())) {
            sender.sendMessage("§e" + MinecraftSetup.lineText(line));
        }
    }

    private void sendPresets(CommandSender sender) {
        sender.sendMessage("§6Setup presets");
        for (SetupPresets.Preset preset : setup.presets()) {
            sender.sendMessage("§e" + preset.id() + " §7- " + preset.name() + ": " + preset.description());
        }
    }

    private static void usage(CommandSender sender) {
        sender.sendMessage("§e/setup §7- open the setup wizard");
        sender.sendMessage("§e/setup status §7- is setup done, and what is on or off");
        sender.sendMessage("§e/setup presets §7- list the starting points");
        sender.sendMessage("§e/setup apply <preset> §7- apply a preset without the menu");
        sender.sendMessage("§e/setup module <module> §7- commands, settings, permissions and data of one module");
        sender.sendMessage("§e/setup reset §7- mark setup as not done (settings stay)");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(SetupMenus.PERMISSION)) return List.of();
        if (args.length == 1) return matching(List.of("status", "presets", "apply", "module", "reset"), args[0]);
        if (args.length == 2 && args[0].equalsIgnoreCase("apply")) {
            return matching(setup.presets().stream().map(SetupPresets.Preset::id).toList(), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("module")) return matching(setup.moduleIdList(), args[1]);
        return List.of();
    }

    private static List<String> matching(List<String> options, String typed) {
        String prefix = typed.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String option : options) if (option.startsWith(prefix)) out.add(option);
        return out;
    }
}
