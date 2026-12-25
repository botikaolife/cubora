package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.LoreWrap;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * The {@code twists} module: runs the funny twists that were ticked for a world, or draws one from time to time.
 * {@code /twist}. The choice itself is a rule of the world, kept by {@link WorldsModule}. Main thread only.
 */
public final class TwistsModule implements Listener, CommandExecutor, TabCompleter {

    public static final String USE = "cubora.twist";
    public static final String ADMIN = "cubora.twist.admin";

    private static final int WRAP = 38;

    /** Registers a listener that does not hear events of worlds for which the test is true. */
    public interface Gate {
        void register(Listener listener, Predicate<String> deaf);
    }

    /** A twist that runs in a world. */
    private static final class Show {
        final WorldsModule.Ground ground;
        /** Drawn by chance, and replaced by another after a while. */
        final boolean random;
        final Twist.Info info;
        final Twist twist;
        /** Who was told to {@link Twist#enter}. */
        final Set<UUID> inside = new HashSet<>();
        Stage stage;
        int seconds;
        boolean on = true;

        Show(WorldsModule.Ground ground, boolean random, Twist.Info info) {
            this.ground = ground;
            this.random = random;
            this.info = info;
            this.twist = info.maker().get();
        }
    }

    private final Plugin plugin;
    private final SettingsService settings;
    private final WorldsModule worlds;
    private final Gate gate;
    private final Map<String, Show> shows = new HashMap<>();
    private BukkitTask clock;

    public TwistsModule(Plugin plugin, SettingsService settings, WorldsModule worlds, Gate gate) {
        this.plugin = plugin;
        this.settings = settings;
        this.worlds = worlds;
        this.gate = gate;
    }

    public void start() {
        clock = Bukkit.getScheduler().runTaskTimer(plugin, this::second, 20, 20);
    }

    public void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        for (Show s : List.copyOf(shows.values())) end(s);
    }

    // ---- running

    private void second() {
        Map<WorldsModule.Ground, String> wanted = worlds.twisted();
        for (Show s : List.copyOf(shows.values())) if (!wants(wanted.get(s.ground), s)) end(s); // changed, removed or a new map
        wanted.forEach((ground, choice) -> {
            if (choice.equals(Twists.RANDOM)) run(ground, choice, null);
            else for (String id : Twists.picked(choice)) run(ground, choice, id);
        });
    }

    private static boolean wants(String choice, Show s) {
        if (choice == null) return false;
        return s.random ? choice.equals(Twists.RANDOM) : Twists.picked(choice).contains(s.info.id());
    }

    private static String key(String world, String twist) {
        return world + "/" + twist;
    }

    /** One second of one twist in a world; {@code id} is null for the drawn one. */
    private void run(WorldsModule.Ground ground, String choice, String id) {
        Show s = shows.get(key(ground.id(), id == null ? Twists.RANDOM : id));
        if (s == null) s = begin(ground, id, null);
        if (s == null) return;
        meet(s);
        int minutes = (int) settings.getInt("twists.random-minutes");
        if (!s.inside.isEmpty()) s.seconds++; // nobody misses a twist
        if (s.random && minutes > 0 && s.seconds >= minutes * 60) {
            end(s);
            s = begin(ground, null, s.info);
            if (s == null) return;
            meet(s);
        }
        safely(s, s.twist::second);
    }

    /** One broken twist must not stop the others, or fill the log every second. */
    private void safely(Show s, Runnable what) {
        if (!s.on) return;
        try {
            what.run();
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "The twist " + s.info.id() + " failed and is stopped in " + s.ground.name() + " until it is chosen again.", e);
            s.on = false;
            HandlerList.unregisterAll(s.twist);
        }
    }

    private Show begin(WorldsModule.Ground ground, String id, Twist.Info last) {
        Twist.Info info = id == null ? Twists.draw(Twists.here(), last, ThreadLocalRandom.current()) : Twists.find(id);
        if (info == null || !info.works()) return null; // made with a newer version
        Show s = new Show(ground, id == null, info);
        s.stage = new Stage(plugin, settings, ground.worlds(), worlds::settled, () -> s.on);
        s.twist.stage = s.stage;
        shows.put(key(ground.id(), id == null ? Twists.RANDOM : id), s);
        gate.register(s.twist, world -> !s.stage.has(world));
        safely(s, s.twist::start);
        return s;
    }

    private void end(Show s) {
        shows.remove(key(s.ground.id(), s.random ? Twists.RANDOM : s.info.id()));
        for (UUID u : List.copyOf(s.inside)) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) out(s, p);
        }
        try {
            s.twist.stop();
        } catch (RuntimeException e) {
            plugin.getLogger().warning("The twist " + s.info.id() + " did not end cleanly: " + e);
        }
        s.on = false;
        HandlerList.unregisterAll(s.twist);
    }

    /** Welcomes who came and says goodbye to who left. */
    private void meet(Show s) {
        for (Player p : s.stage.everyone()) {
            if (!s.inside.add(p.getUniqueId())) continue;
            p.showTitle(Title.title(text(p, "§d" + s.info.name()), text(p, "§7" + s.info.about())));
            Msg.info(p, "The twist here: §f" + s.info.name() + "§7. " + s.info.about());
            safely(s, () -> s.twist.enter(p));
        }
        for (UUID u : List.copyOf(s.inside)) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) s.inside.remove(u);
            else if (!s.stage.has(p.getWorld().getName())) out(s, p);
        }
    }

    private static net.kyori.adventure.text.Component text(Player p, String line) {
        return LegacyComponentSerializer.legacySection().deserialize(Msg.tr(p, line));
    }

    /** Also for a twist that failed: what it did to a player has to be undone. */
    private void out(Show s, Player p) {
        if (!s.inside.remove(p.getUniqueId())) return;
        try {
            s.twist.leave(p);
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().warning("The twist " + s.info.id() + " could not let go of " + p.getName() + ": " + e);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorld(PlayerChangedWorldEvent e) {
        for (Show s : List.copyOf(shows.values())) if (!s.stage.has(e.getPlayer().getWorld().getName())) out(s, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        for (Show s : List.copyOf(shows.values())) out(s, e.getPlayer());
    }

    // ---- /twist

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        boolean staff = sender.hasPermission(ADMIN);
        if (sub.equals("list")) {
            for (Twist.Info t : Twists.ALL) Msg.info(sender, "§f" + t.id() + "§7: " + t.about() + (t.works() ? "" : " §8(" + t.since() + "+)"));
            return true;
        }
        if (sub.equals("start") || sub.equals("stop")) {
            String world = staff && args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : worldFor(sender);
            Show round = shows.values().stream().filter(s -> s.on && s.ground.id().equals(world) && s.twist instanceof Twist.Round).findFirst().orElse(null);
            if (!staff && !settings.getBoolean("twists.swap-anyone")) Msg.err(sender, "Only staff can start and stop this.");
            else if (round == null) Msg.err(sender, "There is no Death Swap in this world.");
            else {
                Twist.Round game = (Twist.Round) round.twist;
                String no = sub.equals("start") ? game.begin(sender.getName()) : game.end(sender.getName());
                if (no != null) Msg.err(sender, no);
                else if (!(sender instanceof Player)) Msg.ok(sender, sub.equals("start") ? "Death Swap begins." : "Death Swap is over.");
            }
            return true;
        }
        if (sub.equals("add") || sub.equals("remove")) {
            String world = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : worldFor(sender);
            Twist.Info twist = args.length > 1 ? Twists.find(args[1]) : null;
            if (!staff) Msg.err(sender, "You don't have permission.");
            else if (twist == null) Msg.err(sender, "Usage: /twist add|remove <twist> [world]");
            else if (world == null) Msg.err(sender, "Name a world too. See /worlds list.");
            else {
                String now = worlds.choice(world);
                if (Twists.picked(now).contains(twist.id()) == sub.equals("add")) Msg.info(sender, "Nothing to change.");
                else worlds.twist(sender, world, Twists.toggle(now, twist.id()));
            }
            return true;
        }
        if (sub.equals("set") || sub.equals("roll")) {
            if (!staff) {
                Msg.err(sender, "You don't have permission.");
                return true;
            }
            int at = sub.equals("set") ? 2 : 1;
            String world = args.length > at ? args[at].toLowerCase(Locale.ROOT) : worldFor(sender);
            if (args.length < at) Msg.err(sender, "Usage: /twist set <twist,twist|random|off> [world]");
            else if (world == null) Msg.err(sender, "Name a world too. See /worlds list.");
            else if (sub.equals("set")) worlds.twist(sender, world, args[1]);
            else roll(sender, world);
            return true;
        }
        if (sender instanceof Player p && staff && worldFor(p) != null) menu(p, worldFor(p));
        else if (shows.isEmpty()) Msg.info(sender, "No world has a twist right now.");
        for (Show s : shows.values()) Msg.info(sender, "§f" + s.ground.name() + "§7: " + s.info.name() + ". " + s.info.about());
        if (staff) Msg.info(sender, "Staff: /twist start|stop | add|remove <twist> [world] | set <random|off> [world] | roll [world] | list. /worlds create fun makes a world for it.");
        return true;
    }

    /** The world someone means who names none: where they stand, or the only one with a twist. */
    private String worldFor(CommandSender sender) {
        if (sender instanceof Player p && worlds.ids().contains(worlds.at(p))) return worlds.at(p);
        List<String> with = shows.values().stream().map(s -> s.ground.id()).distinct().toList();
        return with.size() == 1 ? with.get(0) : null;
    }

    private void roll(CommandSender by, String world) {
        Show s = shows.get(key(world, Twists.RANDOM));
        if (s == null) {
            Msg.err(by, "That world does not draw its twists. /twist set random " + world + " changes that.");
            return;
        }
        end(s);
        Show now = begin(s.ground, null, s.info);
        if (now == null) return;
        meet(now);
        Msg.ok(by, "The new twist: " + now.info.name() + ".");
    }

    /** Tick as many twists as you like; a click changes one and the menu stays open. */
    private void menu(Player p, String world) {
        MenuManager.open(p, MenuManager.paged("Twists for this world", () -> {
            String choice = worlds.choice(world);
            List<MenuManager.Entry> out = new ArrayList<>();
            out.add(entry(p, world, Twists.OFF, "BARRIER", "Everything is as usual.", choice));
            out.add(entry(p, world, Twists.RANDOM, "ENDER_EYE", "A new twist is drawn from time to time.", choice));
            for (Twist.Info t : Twists.here()) {
                if (t == SizeTwist.TINY_REAL) continue; // chosen on the tiny players
                out.add(t == SizeTwist.TINY ? tiny(p, world, choice) : entry(p, world, t.id(), t.icon(), t.about(), choice));
            }
            return out;
        }));
    }

    /** One entry for both kinds of tiny: a left click ticks it, a right click changes the legs. */
    private MenuManager.Entry tiny(Player p, String world, String now) {
        boolean legs = Twists.picked(now).contains(SizeTwist.TINY_REAL.id());
        Twist.Info shown = legs ? SizeTwist.TINY_REAL : SizeTwist.TINY;
        MenuManager.Entry plain = entry(p, world, shown.id(), shown.icon(), shown.about(), now);
        ItemStack item = plain.item().clone();
        ItemMeta meta = item.getItemMeta();
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>(meta.hasLore() ? meta.lore() : List.of());
        lore.add(text(p, legs ? "§7Right-click: usual legs" : "§7Right-click: tiny legs"));
        meta.lore(lore);
        item.setItemMeta(meta);
        return new MenuManager.Entry(item, click -> {
            if (!click.isRightClick()) {
                plain.onClick().accept(click);
                return;
            }
            if (!p.hasPermission(ADMIN)) {
                Msg.err(p, "You don't have permission.");
                return;
            }
            String other = legs ? SizeTwist.TINY.id() : SizeTwist.TINY_REAL.id();
            String current = worlds.choice(world);
            if (!Twists.picked(current).contains(other)) worlds.twist(p, world, Twists.toggle(current, other));
            menu(p, world);
        });
    }

    // ---- choosing on the way in

    /** Whoever comes into an empty Chaos Modes world is asked what to play there. */
    private void offer(Player p) {
        String world = worlds.at(p);
        if (!mayPick(p, world)) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (clock != null && p.isOnline() && world.equals(worlds.at(p)) && mayPick(p, world)) picker(p, world);
        }, 40);
    }

    private boolean mayPick(Player p, String world) {
        if (!settings.getBoolean("twists.pick-on-join") || !p.hasPermission(USE) || !worlds.chaos(world)) return false;
        return Bukkit.getOnlinePlayers().stream().noneMatch(other -> other != p && world.equals(worlds.at(other)));
    }

    private void picker(Player p, String world) {
        MenuManager.open(p, MenuManager.paged("What do you want to play?", () -> {
            List<MenuManager.Entry> out = new ArrayList<>();
            out.add(choose(p, world, Twists.RANDOM, "ENDER_EYE", "Surprise me: a new mode from time to time."));
            for (Twist.Info t : Twists.here()) if (t != VoicesTwist.INFO) out.add(choose(p, world, t.id(), t.icon(), t.about()));
            return out;
        }));
    }

    private MenuManager.Entry choose(Player p, String world, String id, String icon, String about) {
        Material m = Material.matchMaterial(icon);
        List<String> lore = new ArrayList<>(LoreWrap.wrap("§7" + about, WRAP));
        lore.add("§eClick to play");
        return new MenuManager.Entry(Items.make(m == null || !m.isItem() ? Material.PAPER : m, 1, "§d" + Twists.label(id), lore), click -> {
            MenuManager.close(p);
            // Asked again here: somebody may have come in while the menu was open.
            if (!p.hasPermission(ADMIN) && !mayPick(p, world)) {
                Msg.err(p, "Somebody else is playing here now.");
                return;
            }
            worlds.twist(p, world, id);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onArrive(PlayerChangedWorldEvent e) {
        offer(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        offer(e.getPlayer());
    }

    private MenuManager.Entry entry(Player p, String world, String id, String icon, String about, String now) {
        boolean single = id.equals(Twists.OFF) || id.equals(Twists.RANDOM);
        boolean ticked = single ? id.equals(now) : Twists.picked(now).contains(id);
        Material m = Material.matchMaterial(icon);
        List<String> lore = new ArrayList<>(LoreWrap.wrap("§7" + about, WRAP));
        lore.add(ticked ? "§a✔ Chosen" : single ? "§eClick to choose" : "§eClick to add");
        return new MenuManager.Entry(Items.make(m == null || !m.isItem() ? Material.PAPER : m, 1, (ticked ? "§a✔ " : "§d") + Twists.label(id), lore), click -> {
            if (!p.hasPermission(ADMIN)) {
                Msg.err(p, "You don't have permission.");
                return;
            }
            // Asked again here: somebody else may have changed it while the menu was open.
            worlds.twist(p, world, single ? id : Twists.toggle(worlds.choice(world), id));
            menu(p, world);
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(ADMIN)) return args.length == 1 ? Lookup.matching(List.of("list", "start", "stop"), args) : List.of();
        if (args.length == 1) return Lookup.matching(List.of("list", "start", "stop", "add", "remove", "set", "roll"), args);
        if (args.length == 2 && (args[0].equalsIgnoreCase("add") || args[0].equalsIgnoreCase("remove"))) return Lookup.matching(Twists.here().stream().map(Twist.Info::id).toList(), args);
        if (args.length == 2 && args[0].equalsIgnoreCase("set")) return Lookup.matching(Twists.choicesHere(), args);
        if (args.length == 3 && !args[0].equalsIgnoreCase("roll") && !args[0].equalsIgnoreCase("list") || args.length == 2 && args[0].equalsIgnoreCase("roll")) return Lookup.matching(worlds.ids(), args);
        return List.of();
    }
}
