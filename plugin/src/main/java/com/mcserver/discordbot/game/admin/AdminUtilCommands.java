package com.mcserver.discordbot.game.admin;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Toggles;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * The {@code adminutils} module: /fly, /gamemode, /heal, /feed, /god, /speed, /repair, /hat, /workbench, /anvil,
 * /enderchest, /invsee, /near, /tpto, /tphere and /sky. Each command has its own permission ({@code minecord.adminutils.<cmd>},
 * plus {@code .others} to use it on someone else) and its own switch ({@code adminutils.<cmd>}).
 *
 * <p>This class is also the module's listener: god mode and read-only inventory views only work while it is
 * registered, and {@link #shutdown()} clears both, so switching the module off leaves nobody invulnerable.
 */
public final class AdminUtilCommands implements CommandExecutor, TabCompleter, Listener {

    public static final String INVSEE_MODIFY = "minecord.adminutils.invsee.modify";

    private final SettingsService settings;
    private final Set<UUID> gods = new HashSet<>();
    private final Set<UUID> readOnlyViewers = new HashSet<>();

    public AdminUtilCommands(SettingsService settings) {
        this.settings = settings;
    }

    private boolean on;

    public void start() {
        on = true;
    }

    /** Called when the module stops: nobody keeps god mode, read-only views close. */
    public void shutdown() {
        on = false;
        gods.clear();
        for (UUID id : new ArrayList<>(readOnlyViewers)) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.closeInventory();
        }
        readOnlyViewers.clear();
    }

    public boolean isGod(UUID player) {
        return gods.contains(player);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (!sender.hasPermission(AdminRules.permission(name))) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        if (!Toggles.on(settings, sender, AdminRules.key(name), "/" + name)) return true;
        switch (name) {
            case "fly" -> fly(sender, args);
            case "gamemode" -> gamemode(sender, args);
            case "heal" -> heal(sender, args);
            case "feed" -> feed(sender, args);
            case "god" -> god(sender, args);
            case "speed" -> speed(sender, args);
            case "repair" -> repair(sender, args);
            case "hat" -> hat(sender);
            case "workbench" -> { Player p = self(sender); if (p != null) p.openWorkbench(null, true); }
            case "anvil" -> { Player p = self(sender); if (p != null) p.openAnvil(null, true); }
            case "enderchest" -> enderchest(sender, args);
            case "invsee" -> invsee(sender, args);
            case "near" -> near(sender, args);
            case "tpto" -> tpto(sender, args);
            case "tphere" -> tphere(sender, args);
            case "sky" -> sky(sender, args);
            default -> Msg.err(sender, "Unknown command.");
        }
        return true;
    }

    // ---- time and weather -------------------------------------------------------------------------------

    /** What /sky can set: its word, what players read, the menu icon, the time of day or -1, and the weather. */
    private enum Sky {
        DAY("day", "Day", Material.SUNFLOWER, 1000, null),
        NOON("noon", "Noon", Material.GLOWSTONE, 6000, null),
        EVENING("evening", "Evening", Material.ORANGE_DYE, 12000, null),
        NIGHT("night", "Night", Material.CLOCK, 14000, null),
        SUN("sun", "Sunny", Material.YELLOW_DYE, -1, "sun"),
        RAIN("rain", "Rain", Material.WATER_BUCKET, -1, "rain"),
        THUNDER("thunder", "Thunder", Material.TRIDENT, -1, "thunder");

        final String word;
        final String label;
        final Material icon;
        final int time;
        final String weather;

        Sky(String word, String label, Material icon, int time, String weather) {
            this.word = word;
            this.label = label;
            this.icon = icon;
            this.time = time;
            this.weather = weather;
        }
    }

    private void sky(CommandSender sender, String[] args) {
        if (args.length == 0 && sender instanceof Player player) {
            List<MenuManager.Entry> entries = new ArrayList<>();
            for (Sky choice : Sky.values()) {
                entries.add(new MenuManager.Entry(Items.make(choice.icon, 1, "§e" + choice.label, List.of("§7Click to set it")), click -> {
                    player.closeInventory();
                    // Asked again: the menu may have been open while the permission or the switch changed.
                    if (!on || !settings.getBoolean(AdminRules.key("sky"))
                            || !player.hasPermission(AdminRules.permission("sky"))) {
                        Msg.err(player, "You can't use /sky now.");
                        return;
                    }
                    set(player, player.getWorld(), choice);
                }));
            }
            MenuManager.openPaged(player, "Time and weather", entries, 0);
            return;
        }
        Sky choice = null;
        for (Sky s : Sky.values()) if (args.length > 0 && s.word.equalsIgnoreCase(args[0])) choice = s;
        World world = args.length > 1 ? Bukkit.getWorld(args[1])
                : sender instanceof Player p ? p.getWorld() : Bukkit.getWorlds().get(0);
        if (choice == null || world == null) {
            Msg.info(sender, "Usage: /sky <day|noon|evening|night|sun|rain|thunder> [world]");
            return;
        }
        set(sender, world, choice);
    }

    private void set(CommandSender sender, World world, Sky choice) {
        if (world.getEnvironment() != World.Environment.NORMAL) {
            Msg.err(sender, "This world has no day or weather. Name another one: /sky " + choice.word + " <world>");
            return;
        }
        if (choice.time >= 0) world.setTime(choice.time);
        else {
            world.setStorm(!"sun".equals(choice.weather));
            world.setThundering("thunder".equals(choice.weather));
        }
        Msg.ok(sender, choice.label + " in " + world.getName() + ".");
    }

    // ---- commands -------------------------------------------------------------------------------------

    private void fly(CommandSender sender, String[] args) {
        Player target = target(sender, args, 0, "fly");
        if (target == null) return;
        boolean on = !target.getAllowFlight();
        target.setAllowFlight(on);
        if (!on) target.setFlying(false);
        report(sender, target, "Flying " + (on ? "on" : "off"));
    }

    private void gamemode(CommandSender sender, String[] args) {
        if (args.length == 0) {
            Msg.info(sender, "Usage: /gamemode <survival|creative|adventure|spectator> [player]");
            return;
        }
        String mode = AdminRules.gameMode(args[0]);
        if (mode == null) {
            Msg.err(sender, "Unknown game mode: " + args[0] + ". Use survival, creative, adventure or spectator.");
            return;
        }
        Player target = target(sender, args, 1, "gamemode");
        if (target == null) return;
        target.setGameMode(GameMode.valueOf(mode));
        report(sender, target, "Game mode " + mode.toLowerCase(Locale.ROOT));
    }

    private void heal(CommandSender sender, String[] args) {
        Player target = target(sender, args, 0, "heal");
        if (target == null) return;
        AttributeInstance max = target.getAttribute(ServerCompat.maxHealth());
        target.setHealth(max == null ? 20 : max.getValue());
        target.setFoodLevel(20);
        target.setSaturation(20f);
        target.setFireTicks(0);
        report(sender, target, "Healed");
    }

    private void feed(CommandSender sender, String[] args) {
        Player target = target(sender, args, 0, "feed");
        if (target == null) return;
        target.setFoodLevel(20);
        target.setSaturation(20f);
        report(sender, target, "Fed");
    }

    private void god(CommandSender sender, String[] args) {
        Player target = target(sender, args, 0, "god");
        if (target == null) return;
        boolean on = gods.add(target.getUniqueId());
        if (!on) gods.remove(target.getUniqueId());
        report(sender, target, "God mode " + (on ? "on" : "off"));
    }

    private void speed(CommandSender sender, String[] args) {
        if (args.length == 0) {
            Msg.info(sender, "Usage: /speed <1-10> [walk|fly] [player]  (2 = normal walking, 1 = normal flying)");
            return;
        }
        Float value = AdminRules.speed(args[0]);
        if (value == null) {
            Msg.err(sender, "Speed must be a whole number from 1 to " + AdminRules.MAX_SPEED + ".");
            return;
        }
        int next = 1;
        Boolean fly = null;
        if (args.length > 1 && (args[1].equalsIgnoreCase("fly") || args[1].equalsIgnoreCase("walk"))) {
            fly = args[1].equalsIgnoreCase("fly");
            next = 2;
        }
        Player target = target(sender, args, next, "speed");
        if (target == null) return;
        boolean flying = fly != null ? fly : target.isFlying();
        if (flying) target.setFlySpeed(value);
        else target.setWalkSpeed(value);
        report(sender, target, (flying ? "Flying" : "Walking") + " speed " + args[0]);
    }

    private void repair(CommandSender sender, String[] args) {
        Player player = self(sender);
        if (player == null) return;
        boolean all = args.length > 0 && args[0].equalsIgnoreCase("all");
        int fixed = 0;
        if (all) {
            PlayerInventory inv = player.getInventory();
            for (ItemStack item : inv.getContents()) if (fix(item)) fixed++;
        } else if (fix(player.getInventory().getItemInMainHand())) {
            fixed = 1;
        }
        if (fixed == 0) Msg.err(sender, all ? "Nothing in your inventory needed repairing." : "The item in your hand cannot be repaired or is not damaged.");
        else Msg.ok(sender, "Repaired " + fixed + " item" + (fixed == 1 ? "" : "s") + ".");
    }

    private static boolean fix(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable damageable) || !damageable.hasDamage()) return false;
        damageable.setDamage(0);
        item.setItemMeta(meta);
        return true;
    }

    private void hat(CommandSender sender) {
        Player player = self(sender);
        if (player == null) return;
        PlayerInventory inv = player.getInventory();
        ItemStack hand = inv.getItemInMainHand();
        if (hand.getType() == Material.AIR) {
            Msg.err(sender, "Hold the item you want to wear.");
            return;
        }
        ItemStack old = inv.getHelmet();
        inv.setHelmet(hand);
        inv.setItemInMainHand(old);
        Msg.ok(sender, "Enjoy your new hat.");
    }

    private void enderchest(CommandSender sender, String[] args) {
        Player viewer = self(sender);
        if (viewer == null) return;
        Player owner = target(sender, args, 0, "enderchest");
        if (owner == null) return;
        if (owner != viewer && !viewer.hasPermission(INVSEE_MODIFY)) readOnlyViewers.add(viewer.getUniqueId());
        viewer.openInventory(owner.getEnderChest());
    }

    private void invsee(CommandSender sender, String[] args) {
        Player viewer = self(sender);
        if (viewer == null) return;
        if (args.length == 0) {
            Msg.info(sender, "Usage: /invsee <player>");
            return;
        }
        Player owner = Bukkit.getPlayerExact(args[0]);
        if (owner == null) {
            Msg.err(sender, args[0] + " is not online.");
            return;
        }
        if (owner == viewer) {
            Msg.err(sender, "That is your own inventory.");
            return;
        }
        if (!viewer.hasPermission(INVSEE_MODIFY)) {
            readOnlyViewers.add(viewer.getUniqueId());
            Msg.info(sender, "Read-only view of " + owner.getName() + "'s inventory.");
        }
        viewer.openInventory(owner.getInventory());
    }

    private void near(CommandSender sender, String[] args) {
        Player player = self(sender);
        if (player == null) return;
        int radius = (int) settings.getInt("adminutils.near-radius");
        double max = (double) radius * radius;
        List<Player> close = new ArrayList<>();
        for (Player other : player.getWorld().getPlayers()) {
            if (other == player || !player.canSee(other)) continue;
            if (other.getLocation().distanceSquared(player.getLocation()) <= max) close.add(other);
        }
        close.sort(Comparator.comparingDouble(o -> o.getLocation().distanceSquared(player.getLocation())));
        if (close.isEmpty()) {
            Msg.info(sender, "Nobody within " + radius + " blocks.");
            return;
        }
        List<String> parts = new ArrayList<>();
        for (Player p : close) parts.add(p.getName() + " (" + (int) p.getLocation().distance(player.getLocation()) + "m)");
        Msg.info(sender, "Within " + radius + " blocks: " + String.join(", ", parts));
    }

    private void tpto(CommandSender sender, String[] args) {
        Player player = self(sender);
        if (player == null) return;
        if (args.length == 0) {
            Msg.info(sender, "Usage: /tpto <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || target == player) {
            Msg.err(sender, target == null ? args[0] + " is not online." : "You are already there.");
            return;
        }
        player.teleport(target.getLocation());
        Msg.ok(sender, "Teleported to " + target.getName() + ".");
    }

    private void tphere(CommandSender sender, String[] args) {
        Player player = self(sender);
        if (player == null) return;
        if (args.length == 0) {
            Msg.info(sender, "Usage: /tphere <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || target == player) {
            Msg.err(sender, target == null ? args[0] + " is not online." : "You are already here.");
            return;
        }
        target.teleport(player.getLocation());
        Msg.ok(sender, "Brought " + target.getName() + " to you.");
        Msg.info(target, "You were teleported to " + player.getName() + ".");
    }

    // ---- helpers --------------------------------------------------------------------------------------

    private static Player self(CommandSender sender) {
        if (sender instanceof Player p) return p;
        Msg.err(sender, "Only players can use this.");
        return null;
    }

    /** The player named at {@code index}, or the sender. Using it on someone else needs the {@code .others} permission. */
    private static Player target(CommandSender sender, String[] args, int index, String command) {
        if (args.length > index) {
            Player other = Bukkit.getPlayerExact(args[index]);
            if (other == null) {
                Msg.err(sender, args[index] + " is not online.");
                return null;
            }
            if (other != sender && !sender.hasPermission(AdminRules.othersPermission(command))) {
                Msg.err(sender, "You may only use this on yourself.");
                return null;
            }
            return other;
        }
        return self(sender);
    }

    private static void report(CommandSender sender, Player target, String what) {
        if (target == sender) {
            Msg.ok(sender, what + ".");
        } else {
            Msg.ok(sender, what + " for " + target.getName() + ".");
            Msg.info(target, what + " (by " + sender.getName() + ").");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> options = new ArrayList<>();
        if (name.equals("gamemode") && args.length == 1) options.addAll(List.of("survival", "creative", "adventure", "spectator"));
        else if (name.equals("speed") && args.length == 1) for (int i = 1; i <= AdminRules.MAX_SPEED; i++) options.add(Integer.toString(i));
        else if (name.equals("speed") && args.length == 2) options.addAll(List.of("walk", "fly"));
        else if (name.equals("repair") && args.length == 1) options.add("all");
        else if (!List.of("hat", "workbench", "anvil", "near", "repair").contains(name)) {
            for (Player p : Bukkit.getOnlinePlayers()) options.add(p.getName());
        }
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }

    // ---- listener --------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player p && gods.contains(p.getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player p && gods.contains(p.getUniqueId()) && event.getFoodLevel() < p.getFoodLevel()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        if (readOnlyViewers.contains(event.getWhoClicked().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent event) {
        if (readOnlyViewers.contains(event.getWhoClicked().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        readOnlyViewers.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        readOnlyViewers.remove(event.getPlayer().getUniqueId());
        gods.remove(event.getPlayer().getUniqueId());
    }
}
