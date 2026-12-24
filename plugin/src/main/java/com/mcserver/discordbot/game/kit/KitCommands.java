package com.mcserver.discordbot.game.kit;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/** /kit [name] and /kits; staff also change what is in a kit with /kit set, add, remove, show and join. */
public final class KitCommands implements CommandExecutor, TabCompleter {

    public static final String MANAGE = "minecord.kit.manage";

    private static final List<String> CHANGES = List.of("set", "add", "remove", "show", "join");
    private static final int SLOTS = 36;

    private final GameConfig config;
    private final KitService service;
    private final AuditLog audit;

    public KitCommands(GameConfig config, KitService service, AuditLog audit) {
        this.audit = audit;
        this.config = config;
        this.service = service;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("kit") && args.length >= 2 && CHANGES.contains(args[0].toLowerCase(Locale.ROOT))) {
            change(sender, args);
            return true;
        }
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can claim kits.");
            return true;
        }
        if (!config.kitsEnabled()) {
            Msg.err(player, "Kits are turned off on this server.");
            return true;
        }
        if (args.length == 0 || command.getName().equalsIgnoreCase("kits")) {
            service.openMenu(player);
            return true;
        }
        KitManager.Kit kit = service.kits().get(args[0]);
        if (kit == null || !service.mayUse(player, kit)) {
            Msg.err(player, "No kit called '" + args[0] + "'. Use /kits to see yours.");
            return true;
        }
        service.claim(player, kit);
        return true;
    }

    private void change(CommandSender sender, String[] args) {
        if (!sender.hasPermission(MANAGE)) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        if (!config.kitsEnabled()) {
            Msg.err(sender, "Kits are turned off on this server.");
            return;
        }
        String what = args[0].toLowerCase(Locale.ROOT);
        String id = args[1];
        if (!id.matches("[A-Za-z0-9_-]{1,24}")) {
            Msg.err(sender, "Kit names may use letters, numbers, - and _ (1 to 24 characters).");
            return;
        }
        KitManager.Kit known = service.kits().get(id);
        if (known == null && !what.equals("set") && !what.equals("add")) {
            Msg.err(sender, "No kit called '" + id + "'.");
            return;
        }
        switch (what) {
            case "show" -> {
                Msg.info(sender, "Kit " + known.id() + (known.giveOnFirstJoin() ? " (given to new players)" : "") + ":");
                for (ItemStack item : known.items()) Msg.info(sender, "- " + item.getAmount() + "x " + item.getType().name().toLowerCase(Locale.ROOT));
            }
            case "set" -> {
                if (!(sender instanceof Player player)) {
                    Msg.err(sender, "From the console use /kit add <name> <item> [amount].");
                    return;
                }
                List<Object> items = new ArrayList<>();
                for (ItemStack item : player.getInventory().getContents()) {
                    if (item != null && !item.getType().isAir()) items.add(KitManager.written(item));
                }
                if (items.isEmpty() || items.size() > SLOTS) {
                    Msg.err(sender, items.isEmpty() ? "Carry what the kit should hold, then type this again."
                            : "A kit holds at most " + SLOTS + " stacks, you carry " + items.size() + ".");
                    return;
                }
                save(sender, id, "set", kit -> {
                    kit.set("items", items);
                    return null;
                }, "The " + id + " kit is now what you carry (" + items.size() + " stacks).");
            }
            case "add" -> {
                Material material = args.length > 2 ? Material.matchMaterial(args[2]) : null;
                int amount = args.length > 3 ? number(args[3]) : 1;
                if (material == null || !material.isItem() || material.isAir() || amount < 1 || amount > material.getMaxStackSize()) {
                    Msg.err(sender, "Usage: /kit add <name> <item> [amount, at most one stack]");
                    return;
                }
                save(sender, id, "add", kit -> {
                    List<Object> items = new ArrayList<>(kit.getList("items", List.of()));
                    if (items.size() >= SLOTS) return "That kit is full.";
                    items.add(material.name() + " " + amount);
                    kit.set("items", items);
                    return null;
                }, "Added " + amount + "x " + material.name().toLowerCase(Locale.ROOT) + " to the " + id + " kit.");
            }
            case "remove" -> {
                Material material = args.length > 2 ? Material.matchMaterial(args[2]) : null;
                if (material == null) {
                    Msg.err(sender, "Usage: /kit remove <name> <item>");
                    return;
                }
                save(sender, id, "remove", kit -> {
                    List<Object> items = new ArrayList<>(kit.getList("items", List.of()));
                    if (!items.removeIf(entry -> material == materialOf(entry))) return "That item is not in the kit.";
                    if (items.isEmpty() && kit.getStringList("commands").isEmpty()) return "A kit can't be empty.";
                    kit.set("items", items);
                    return null;
                }, "Removed " + material.name().toLowerCase(Locale.ROOT) + " from the " + id + " kit.");
            }
            default -> { // join
                if (args.length < 3 || !args[2].equalsIgnoreCase("on") && !args[2].equalsIgnoreCase("off")) {
                    Msg.err(sender, "Usage: /kit join <name> <on|off>  (give it to new players)");
                    return;
                }
                boolean on = args[2].equalsIgnoreCase("on");
                save(sender, id, "join", kit -> {
                    kit.set("give-on-first-join", on);
                    return null;
                }, on ? "New players get the " + id + " kit." : "New players no longer get the " + id + " kit.");
            }
        }
    }

    private void save(CommandSender sender, String id, String what, Function<ConfigurationSection, String> change, String done) {
        String problem = service.kits().edit(id, change);
        if (problem != null) {
            Msg.err(sender, problem);
            return;
        }
        audit.record(sender.getName(), "kit." + what, id, "");
        Msg.ok(sender, done);
    }

    private static Material materialOf(Object entry) {
        Object name = entry instanceof Map<?, ?> map ? map.get("material") : String.valueOf(entry).trim().split("\\s+")[0];
        return name == null ? null : Material.matchMaterial(String.valueOf(name));
    }

    private static int number(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("kit") && sender.hasPermission(MANAGE) && args.length > 1
                && CHANGES.contains(args[0].toLowerCase(Locale.ROOT))) {
            if (args.length == 2) return Lookup.matching(service.kits().all().stream().map(KitManager.Kit::id).toList(), args);
            if (args.length == 3 && args[0].equalsIgnoreCase("join")) return Lookup.matching(List.of("on", "off"), args);
            return List.of();
        }
        if (!(sender instanceof Player player) || args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (KitManager.Kit k : service.kits().all()) {
            if (service.mayUse(player, k) && service.rankAllows(player, k) && k.id().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(k.id());
        }
        if (sender.hasPermission(MANAGE)) {
            for (String word : CHANGES) if (word.startsWith(prefix)) out.add(word);
        }
        return out;
    }
}
