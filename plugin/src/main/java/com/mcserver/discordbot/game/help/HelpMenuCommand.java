package com.mcserver.discordbot.game.help;

import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code /help}: a topic menu for players, plain chat for the console and for {@code /help chat|<topic>}.
 * Only lists commands the sender may run, whose module is on and which have an executor.
 */
public final class HelpMenuCommand implements CommandExecutor, TabCompleter {

    private final JavaPlugin plugin;
    private final SettingsService settings;

    public HelpMenuCommand(JavaPlugin plugin, SettingsService settings) {
        this.plugin = plugin;
        this.settings = settings;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        List<HelpTopics.Topic> topics = topicsFor(sender);
        if (args.length == 0 && sender instanceof Player player) {
            MenuManager.open(player, this::root);
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("chat")) {
            sendTopics(sender, topics, label);
            return true;
        }
        HelpTopics.Topic topic = topics.stream()
                .filter(t -> t.id().equals(args[0].toLowerCase(Locale.ROOT)))
                .findFirst().orElse(null);
        if (topic == null) {
            Msg.raw(sender, "§cNo help topic called " + args[0] + ".");
            sendTopics(sender, topics, label);
            return true;
        }
        Msg.raw(sender, "§6" + topic.title());
        for (HelpTopics.Entry entry : topic.entries()) {
            sender.sendMessage(line(sender, plugin.getCommand(entry.command())));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String typed = args[0].toLowerCase(Locale.ROOT);
        List<String> options = new ArrayList<>(topicsFor(sender).stream().map(HelpTopics.Topic::id).toList());
        options.add("chat");
        return options.stream().filter(o -> o.startsWith(typed)).toList();
    }

    private List<HelpTopics.Topic> topicsFor(CommandSender sender) {
        return HelpTopics.visible(entry -> {
            if (entry.module() != null && !settings.isModuleEnabled(entry.module())) return false;
            PluginCommand listed = plugin.getCommand(entry.command());
            // An unset executor is the plugin itself: e.g. the linking commands when there is no bot token.
            if (listed == null || listed.getExecutor() == plugin) return false;
            String permission = listed.getPermission();
            return permission == null || sender.hasPermission(permission);
        });
    }

    private MenuManager.Menu root(Player player) {
        List<HelpTopics.Topic> topics = topicsFor(player);
        MenuManager.Menu menu = new MenuManager.Menu("Help", 3);
        int slot = 0;
        for (HelpTopics.Topic topic : topics) {
            Material icon = Material.matchMaterial(topic.icon());
            menu.set(slot++, Items.make(icon == null ? Material.BOOK : icon, "§e" + topic.title(),
                            "§7" + topic.entries().size() + " commands"),
                    e -> MenuManager.push(player, MenuManager.paged(topic.title(), entries(player, topic))));
        }
        return menu;
    }

    private List<MenuManager.Entry> entries(Player player, HelpTopics.Topic topic) {
        List<MenuManager.Entry> list = new ArrayList<>();
        for (HelpTopics.Entry entry : topic.entries()) {
            PluginCommand listed = plugin.getCommand(entry.command());
            list.add(new MenuManager.Entry(
                    Items.make(Material.PAPER, "§e" + listed.getUsage(),
                            "§7" + listed.getDescription(), "§8Click to put it in your chat box"),
                    e -> {
                        MenuManager.close(player);
                        player.sendMessage(line(player, listed));
                    }));
        }
        return list;
    }

    private static void sendTopics(CommandSender sender, List<HelpTopics.Topic> topics, String label) {
        Msg.raw(sender, "§6Minecord help");
        for (HelpTopics.Topic topic : topics) {
            Msg.raw(sender, "§e/" + label + " " + topic.id() + " §7- " + Msg.tr(sender, topic.title()));
        }
    }

    /** One command as a chat line; clicking it fills the chat box without running anything. */
    private static Component line(CommandSender to, PluginCommand command) {
        return Component.text(command.getUsage(), NamedTextColor.YELLOW)
                .append(Component.text(" - " + Msg.tr(to, command.getDescription()), NamedTextColor.GRAY))
                .clickEvent(ClickEvent.suggestCommand("/" + command.getName() + " "))
                .hoverEvent(HoverEvent.showText(Component.text(Msg.tr(to, "Click to type this command"))));
    }
}
