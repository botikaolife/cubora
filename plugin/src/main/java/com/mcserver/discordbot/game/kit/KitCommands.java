package com.mcserver.discordbot.game.kit;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;
import org.bukkit.Bukkit;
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
import java.util.function.BiConsumer;
import java.util.function.Function;

/** /kit [name] and /kits; staff also change what is in a kit with /kit set, add, remove, show and join. */
public final class KitCommands implements CommandExecutor, TabCompleter {

    public static final String MANAGE = "minecord.kit.manage";

    private static final List<String> CHANGES = List.of("set", "add", "remove", "show", "join");
    private static final int SLOTS = 36;
    private static final String STARTER = "starter";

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
            change(sender, args, (ok, text) -> {
                if (ok) Msg.ok(sender, text);
                else Msg.err(sender, text);
            });
            return true;
        }
        if (command.getName().equalsIgnoreCase("kit") && args.length >= 1 && args[0].equalsIgnoreCase("json")) {
            json(sender, args);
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

    private void change(CommandSender sender, String[] args, BiConsumer<Boolean, String> reply) {
        if (!sender.hasPermission(MANAGE)) {
            reply.accept(false, "You don't have permission.");
            return;
        }
        if (!config.kitsEnabled()) {
            reply.accept(false, "Kits are turned off on this server.");
            return;
        }
        String what = args[0].toLowerCase(Locale.ROOT);
        String id = args[1];
        if (!id.matches("[A-Za-z0-9_-]{1,24}")) {
            reply.accept(false, "Kit names may use letters, numbers, - and _ (1 to 24 characters).");
            return;
        }
        KitManager.Kit known = service.kits().get(id);
        if (known == null && !what.equals("set") && !what.equals("add")) {
            reply.accept(false, "No kit called '" + id + "'.");
            return;
        }
        switch (what) {
            case "show" -> {
                Msg.info(sender, "Kit " + known.id() + (known.giveOnFirstJoin() ? " (given to new players)" : "") + ":");
                for (ItemStack item : known.items()) Msg.info(sender, "- " + item.getAmount() + "x " + item.getType().name().toLowerCase(Locale.ROOT));
            }
            case "set" -> {
                Player player = args.length > 2 ? Bukkit.getPlayerExact(args[2]) : sender instanceof Player self ? self : null;
                if (player == null) {
                    reply.accept(false, args.length > 2 ? args[2] + " is not online." : "Name whose items to copy: /kit set <name> <player>");
                    return;
                }
                List<Object> items = new ArrayList<>();
                for (ItemStack item : player.getInventory().getContents()) {
                    if (item != null && !item.getType().isAir()) items.add(KitManager.written(item));
                }
                if (items.isEmpty() || items.size() > SLOTS) {
                    reply.accept(false, items.isEmpty() ? "Carry what the kit should hold, then type this again."
                            : "A kit holds at most " + SLOTS + " stacks, you carry " + items.size() + ".");
                    return;
                }
                save(sender, reply, id, "set", kit -> {
                    kit.set("items", items);
                    return null;
                }, "The " + id + " kit is now what " + player.getName() + " carries (" + items.size() + " stacks).");
            }
            case "add" -> {
                Material material = args.length > 2 ? Material.matchMaterial(args[2]) : null;
                int amount = args.length > 3 ? number(args[3]) : 1;
                if (material == null || !material.isItem() || material.isAir() || amount < 1 || amount > material.getMaxStackSize()) {
                    reply.accept(false, args.length > 2 ? "That can't be added: there is no item called " + args[2] + ", or the amount is more than one stack." : "Usage: /kit add <name> <item> [amount]");
                    return;
                }
                save(sender, reply, id, "add", kit -> {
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
                    reply.accept(false, "Usage: /kit remove <name> <item>");
                    return;
                }
                save(sender, reply, id, "remove", kit -> {
                    List<Object> items = new ArrayList<>(kit.getList("items", List.of()));
                    if (!items.removeIf(entry -> material == materialOf(entry))) return "That item is not in the kit.";
                    if (items.isEmpty() && kit.getStringList("commands").isEmpty()) return "A kit can't be empty.";
                    kit.set("items", items);
                    return null;
                }, "Removed " + material.name().toLowerCase(Locale.ROOT) + " from the " + id + " kit.");
            }
            default -> { // join
                if (args.length < 3 || !args[2].equalsIgnoreCase("on") && !args[2].equalsIgnoreCase("off")) {
                    reply.accept(false, "Usage: /kit join <name> <on|off>  (give it to new players)");
                    return;
                }
                boolean on = args[2].equalsIgnoreCase("on");
                save(sender, reply, id, "join", kit -> {
                    kit.set("give-on-first-join", on);
                    return null;
                }, on ? "New players get the " + id + " kit." : "New players no longer get the " + id + " kit.");
            }
        }
    }

    private void save(CommandSender sender, BiConsumer<Boolean, String> reply, String id, String what, Function<ConfigurationSection, String> change, String done) {
        String problem = service.kits().edit(id, change);
        if (problem != null) {
            reply.accept(false, problem);
            return;
        }
        audit.record(sender.getName(), "kit." + what, id, "");
        reply.accept(true, done);
    }

    /** What the launcher asks about the starter kit: one line with all of it, or one line saying how a change went. */
    private void json(CommandSender sender, String[] args) {
        if (!sender.hasPermission(MANAGE)) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        if (args.length == 1) {
            KitManager.Kit kit = service.kits().get(STARTER);
            DataArray items = DataArray.empty();
            if (kit != null) {
                for (ItemStack item : kit.items()) {
                    DataObject one = DataObject.empty();
                    one.put("item", item.getType().name().toLowerCase(Locale.ROOT));
                    one.put("amount", item.getAmount());
                    one.put("special", item.hasItemMeta());
                    items.add(one);
                }
            }
            DataObject all = DataObject.empty();
            all.put("version", 1);
            all.put("firstJoin", kit != null && kit.giveOnFirstJoin());
            all.put("items", items);
            sender.sendMessage("Cubora kit: " + all);
            return;
        }
        List<String> words = new ArrayList<>(List.of(args[1].toLowerCase(Locale.ROOT).replace("copy", "set"), STARTER));
        words.addAll(List.of(args).subList(2, args.length));
        if (!CHANGES.contains(words.get(0)) || words.get(0).equals("show") || words.get(0).equals("set") && words.size() < 3) {
            sender.sendMessage("Cubora kit failed: Unknown change.");
            return;
        }
        change(sender, words.toArray(String[]::new), (ok, text) -> sender.sendMessage("Cubora kit " + (ok ? "done: " : "failed: ") + text));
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
