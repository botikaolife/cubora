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
import org.bukkit.event.player.PlayerQuitEvent;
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
 * The {@code twists} module: runs the funny twist that was chosen for a world, or draws one from time to time.
 * {@code /twist}. The choice itself is a rule of the world, kept by {@link WorldsModule}. Main thread only.
 */
public final class TwistsModule implements Listener, CommandExecutor, TabCompleter {

    public static final String USE = "minecord.twist";
    public static final String ADMIN = "minecord.twist.admin";

    private static final int WRAP = 38;

    /** Registers a listener that does not hear events of worlds for which the test is true. */
    public interface Gate {
        void register(Listener listener, Predicate<String> deaf);
    }

    /** A twist that runs in a world. */
    private static final class Show {
        final WorldsModule.Ground ground;
        final String choice;
        final Twist.Info info;
        final Twist twist;
        /** Who was told to {@link Twist#enter}. */
        final Set<UUID> inside = new HashSet<>();
        Stage stage;
        int seconds;
        boolean on = true;

        Show(WorldsModule.Ground ground, String choice, Twist.Info info) {
            this.ground = ground;
            this.choice = choice;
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
        for (Show s : List.copyOf(shows.values())) if (!s.choice.equals(wanted.get(s.ground))) end(s); // changed, removed or a new map
        wanted.forEach((ground, choice) -> {
            Show s = shows.get(ground.id());
            if (s == null) s = begin(ground, choice, null);
            if (s == null) return;
            meet(s);
            int minutes = (int) settings.getInt("twists.random-minutes");
            if (!s.inside.isEmpty()) s.seconds++; // nobody misses a twist
            if (choice.equals(Twists.RANDOM) && minutes > 0 && s.seconds >= minutes * 60) {
                end(s);
                s = begin(ground, choice, s.info);
                if (s == null) return;
                meet(s);
            }
            safely(s, s.twist::second);
        });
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

    private Show begin(WorldsModule.Ground ground, String choice, Twist.Info last) {
        Twist.Info info = choice.equals(Twists.RANDOM) ? Twists.draw(Twists.here(), last, ThreadLocalRandom.current()) : Twists.find(choice);
        if (info == null || !info.works()) return null; // made with a newer version
        Show s = new Show(ground, choice, info);
        s.stage = new Stage(plugin, settings, ground.worlds(), worlds::settled, () -> s.on);
        s.twist.stage = s.stage;
        shows.put(ground.id(), s);
        gate.register(s.twist, world -> !s.stage.has(world));
        safely(s, s.twist::start);
        return s;
    }

    private void end(Show s) {
        shows.remove(s.ground.id());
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
        if (sub.equals("set") || sub.equals("roll")) {
            if (!staff) {
                Msg.err(sender, "You don't have permission.");
                return true;
            }
            int at = sub.equals("set") ? 2 : 1;
            String world = args.length > at ? args[at].toLowerCase(Locale.ROOT) : worldFor(sender);
            if (args.length < at) Msg.err(sender, "Usage: /twist set <twist|random|off> [world]");
            else if (world == null) Msg.err(sender, "Name a world too. See /worlds list.");
            else if (sub.equals("set")) worlds.twist(sender, world, args[1]);
            else roll(sender, world);
            return true;
        }
        if (sender instanceof Player p && staff && worldFor(p) != null) menu(p, worldFor(p));
        else if (shows.isEmpty()) Msg.info(sender, "No world has a twist right now.");
        for (Show s : shows.values()) Msg.info(sender, "§f" + s.ground.name() + "§7: " + s.info.name() + ". " + s.info.about());
        if (staff) Msg.info(sender, "Staff: /twist set <twist|random|off> [world] | roll [world] | list. /worlds create fun makes a world for it.");
        return true;
    }

    /** The world someone means who names none: where they stand, or the only one with a twist. */
    private String worldFor(CommandSender sender) {
        if (sender instanceof Player p && worlds.ids().contains(worlds.at(p))) return worlds.at(p);
        return shows.size() == 1 ? shows.keySet().iterator().next() : null;
    }

    private void roll(CommandSender by, String world) {
        Show s = shows.get(world);
        if (s == null || !s.choice.equals(Twists.RANDOM)) {
            Msg.err(by, "That world does not draw its twists. /twist set random " + world + " changes that.");
            return;
        }
        end(s);
        Show now = begin(s.ground, s.choice, s.info);
        if (now == null) return;
        meet(now);
        Msg.ok(by, "The new twist: " + now.info.name() + ".");
    }

    private void menu(Player p, String world) {
        MenuManager.open(p, MenuManager.paged("Twist for this world", () -> {
            Show s = shows.get(world);
            String choice = s == null ? Twists.OFF : s.choice;
            List<MenuManager.Entry> out = new ArrayList<>();
            out.add(entry(p, world, Twists.OFF, "BARRIER", "Everything is as usual.", choice));
            out.add(entry(p, world, Twists.RANDOM, "ENDER_EYE", "A new twist is drawn from time to time.", choice));
            for (Twist.Info t : Twists.here()) out.add(entry(p, world, t.id(), t.icon(), t.about(), choice));
            return out;
        }));
    }

    private MenuManager.Entry entry(Player p, String world, String id, String icon, String about, String now) {
        Material m = Material.matchMaterial(icon);
        List<String> lore = new ArrayList<>(LoreWrap.wrap("§7" + about, WRAP));
        lore.add(id.equals(now) ? "§aChosen" : "§eClick to choose");
        return new MenuManager.Entry(Items.make(m == null || !m.isItem() ? Material.PAPER : m, 1, "§d" + Twists.label(id), lore), click -> {
            MenuManager.close(p);
            if (p.hasPermission(ADMIN)) worlds.twist(p, world, id);
            else Msg.err(p, "You don't have permission.");
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(ADMIN)) return args.length == 1 ? Lookup.matching(List.of("list"), args) : List.of();
        if (args.length == 1) return Lookup.matching(List.of("list", "set", "roll"), args);
        if (args.length == 2 && args[0].equalsIgnoreCase("set")) return Lookup.matching(Twists.choicesHere(), args);
        if (args.length == 3 && args[0].equalsIgnoreCase("set") || args.length == 2 && args[0].equalsIgnoreCase("roll")) return Lookup.matching(worlds.ids(), args);
        return List.of();
    }
}
