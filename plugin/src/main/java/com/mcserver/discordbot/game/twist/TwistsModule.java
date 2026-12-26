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
 * The {@code twists} module, which players know as challenges: runs what was ticked for a world, or draws one from time
 * to time. Nothing happens by itself: people who come in read what is waiting, and somebody starts it with
 * {@code /challenge start} or a click. The choice itself is a rule of the world, kept by {@link WorldsModule}. Main
 * thread only.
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

    private enum Phase { WAITING, COUNTING, ON }

    /** What goes on in one world: a challenge waits there, is about to begin or runs. Forgotten when the server stops. */
    private static final class Game {
        final WorldsModule.Ground ground;
        Phase phase = Phase.WAITING;
        String choice;
        int clock;
        /** Seconds nobody has been there. */
        int empty;
        boolean died;
        /** Who has read what waits here. */
        final Set<UUID> told = new HashSet<>();

        Game(WorldsModule.Ground ground, String choice) {
            this.ground = ground;
            this.choice = choice;
        }
    }

    private static final int EMPTY_SECONDS = 5 * 60;
    /** Seconds between two reminders above the hotbar while a challenge waits. */
    private static final int REMIND = 20;
    private static final int MORNING = 1000;
    private static final int EVENING = 11500;

    private final Map<String, Game> games = new HashMap<>();
    private final Plugin plugin;
    private final SettingsService settings;
    private final WorldsModule worlds;
    private final Gate gate;
    private final Map<String, Show> shows = new HashMap<>();
    private BukkitTask clock;
    private java.util.function.BooleanSupplier hunting = () -> false;

    public TwistsModule(Plugin plugin, SettingsService settings, WorldsModule worlds, Gate gate) {
        this.plugin = plugin;
        this.settings = settings;
        this.worlds = worlds;
        this.gate = gate;
    }

    /** @param running whether a round of Manhunt is played, whose world has its challenge exactly that long */
    public void manhunt(java.util.function.BooleanSupplier running) {
        hunting = running;
    }

    public void start() {
        clock = Bukkit.getScheduler().runTaskTimer(plugin, this::second, 20, 20);
    }

    public void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        for (Show s : List.copyOf(shows.values())) end(s);
        games.clear();
    }

    // ---- waiting and starting

    /** A challenge that is played, not only sounds that are heard. */
    private static boolean playable(String choice) {
        return choice.equals(Twists.RANDOM) || Twists.picked(choice).stream().anyMatch(id -> !id.equals(Twists.VOICES));
    }

    private boolean on(WorldsModule.Ground ground) {
        Game g = games.get(ground.id());
        return g != null && g.phase == Phase.ON;
    }

    private Stage stage(WorldsModule.Ground ground) {
        return new Stage(plugin, settings, ground.worlds(), worlds::settled, () -> true, why -> { });
    }

    private boolean mayStart(CommandSender who) {
        return who.hasPermission(ADMIN) || who.hasPermission(USE) && settings.getBoolean("twists.swap-anyone");
    }

    /** Why this can't be played now, or null. */
    private String problem(Game g) {
        int here = stage(g.ground).players().size();
        if (here == 0) return "Somebody has to be in that world, in survival mode.";
        for (String id : Twists.picked(g.choice)) {
            Twist.Info t = Twists.find(id);
            if (t != null && t.players() > here) return t.name() + " needs at least " + t.players() + " players in this world.";
        }
        return null;
    }

    private void waiting(Game g) {
        Stage stage = stage(g.ground);
        List<Player> here = stage.everyone();
        if (here.isEmpty()) return;
        if (worlds.chaos(g.ground.id())) day(g);
        g.clock++;
        for (Player p : here) {
            if (g.told.add(p.getUniqueId())) invite(p, g);
            else if (g.clock % REMIND < 4) stage.hint(p, "§eChallenge: " + Twists.label(g.choice) + " §7· /challenge start");
        }
    }

    /** Says what waits here and how to begin. */
    private void invite(Player p, Game g) {
        Stage stage = stage(g.ground);
        p.showTitle(Title.title(text(p, "§d" + Twists.label(g.choice)), text(p, "§7Nothing happens until somebody starts it")));
        if (g.choice.equals(Twists.RANDOM)) Msg.info(p, "§fRandom challenge§7: one is drawn when it starts, and a new one from time to time.");
        for (String id : Twists.picked(g.choice)) if (Twists.find(id) != null) Msg.info(p, "§f" + Twists.find(id).name() + "§7: " + Twists.find(id).about());
        if (mayStart(p)) stage.button(p, "Everybody ready?", "[Start]", "/challenge start");
        else Msg.info(p, "Staff can start it with /challenge start.");
        if (mayPick(p, g.ground.id())) stage.button(p, "Rather something else?", "[Choose a challenge]", "/challenge pick");
    }

    private void counting(Game g) {
        Stage stage = stage(g.ground);
        String no = problem(g);
        if (no != null) {
            g.phase = Phase.WAITING;
            stage.tell("The challenge was called off: " + no);
            return;
        }
        if (g.clock > 0) {
            if (g.clock <= 5 || g.clock % 5 == 0) for (Player p : stage.players()) stage.title(p, "§e" + g.clock, "§7" + Twists.label(g.choice));
            g.clock--;
            return;
        }
        g.phase = Phase.ON;
        g.empty = 0;
        g.died = false;
        if (worlds.chaos(g.ground.id())) {
            for (String name : g.ground.worlds()) {
                org.bukkit.World w = Bukkit.getWorld(name);
                if (w != null && w.getEnvironment() == org.bukkit.World.Environment.NORMAL) w.setTime(MORNING);
            }
            for (Player p : stage.players()) { // a fair start
                org.bukkit.attribute.AttributeInstance most = p.getAttribute(com.mcserver.discordbot.compat.ServerCompat.maxHealth());
                p.setHealth(most == null ? 20 : most.getValue());
                p.setFoodLevel(20);
            }
        }
    }

    /** Makes it morning if it is getting dark. */
    private static void day(Game g) {
        for (String name : g.ground.worlds()) {
            org.bukkit.World w = Bukkit.getWorld(name);
            if (w != null && w.getEnvironment() == org.bukkit.World.Environment.NORMAL && w.getTime() > EVENING) w.setTime(MORNING);
        }
    }

    /** Null when the countdown begins, or the reason why not. */
    private String begin(Game g, String by) {
        if (g.phase != Phase.WAITING) return "The challenge is running already. /challenge stop ends it.";
        if (g.ground.equals(worlds.manhunt())) return "The challenge in this world begins with the Manhunt.";
        String no = problem(g);
        if (no != null) return no;
        g.phase = Phase.COUNTING;
        g.clock = (int) settings.getInt("twists.swap-countdown");
        stage(g.ground).tell("§f" + by + "§7 started the challenge: §f" + Twists.label(g.choice) + "§7.");
        return null;
    }

    /** Everything is as usual again until somebody starts it anew. */
    private void over(Game g, String why) {
        g.phase = Phase.WAITING;
        g.clock = 0;
        for (Show s : List.copyOf(shows.values())) if (s.ground.equals(g.ground) && !s.info.id().equals(Twists.VOICES)) end(s);
        Stage stage = stage(g.ground);
        for (Player p : stage.everyone()) {
            Msg.info(p, why);
            stage.title(p, "§aThe challenge is over", "§7" + Twists.label(g.choice));
            if (mayStart(p)) stage.button(p, "Another round?", "[Start again]", "/challenge start");
            g.told.add(p.getUniqueId());
        }
    }

    /** The first death of a round at night is followed by a new day, so nobody comes back empty-handed into the dark. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(org.bukkit.event.player.PlayerRespawnEvent e) {
        for (Game g : games.values()) {
            if (g.phase != Phase.ON || g.died || !worlds.chaos(g.ground.id()) || !g.ground.worlds().contains(e.getPlayer().getWorld().getName())) continue;
            g.died = true;
            day(g);
        }
    }

    // ---- running

    private void second() {
        Map<WorldsModule.Ground, String> wanted = worlds.twisted();
        games.values().removeIf(g -> !wanted.containsKey(g.ground) || !playable(wanted.get(g.ground)));
        for (Show s : List.copyOf(shows.values())) { // stopped, changed, removed or a new map
            if (!wants(wanted.get(s.ground), s) || !on(s.ground) && !s.info.id().equals(Twists.VOICES)) end(s);
        }
        wanted.forEach((ground, choice) -> {
            if (Twists.picked(choice).contains(Twists.VOICES)) run(ground, Twists.VOICES); // hearing your own sounds needs no start
            if (!playable(choice)) return;
            Game g = games.computeIfAbsent(ground.id(), k -> new Game(ground, choice));
            if (!g.choice.equals(choice)) {
                g.choice = choice;
                g.told.clear();
            }
            g.told.removeIf(u -> Bukkit.getPlayer(u) == null || !ground.worlds().contains(Bukkit.getPlayer(u).getWorld().getName()));
            if (ground.equals(worlds.manhunt())) { // begins and ends with the hunt
                boolean hunt = hunting.getAsBoolean();
                if (!hunt && g.phase == Phase.ON) {
                    for (Show s : List.copyOf(shows.values())) if (s.ground.equals(ground) && !s.info.id().equals(Twists.VOICES)) end(s);
                }
                g.phase = hunt ? Phase.ON : Phase.WAITING;
                if (!hunt) return;
            }
            switch (g.phase) {
                case WAITING -> waiting(g);
                case COUNTING -> counting(g);
                case ON -> {
                    g.empty = stage(ground).everyone().isEmpty() ? g.empty + 1 : 0;
                    if (g.empty >= EMPTY_SECONDS) over(g, "Nobody was here any more.");
                    else if (choice.equals(Twists.RANDOM)) run(ground, null);
                    else for (String id : Twists.picked(choice)) if (!id.equals(Twists.VOICES)) run(ground, id);
                }
            }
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
    private void run(WorldsModule.Ground ground, String id) {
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
        Twist.Info info = id == null ? Twists.draw(Twists.here(), last, stage(ground).players().size(), ThreadLocalRandom.current()) : Twists.find(id);
        if (info == null || !info.works()) return null; // made with a newer version
        Show s = new Show(ground, id == null, info);
        s.stage = new Stage(plugin, settings, ground.worlds(), worlds::settled, () -> s.on, why -> {
            Game g = games.get(ground.id());
            if (g != null && g.phase == Phase.ON) over(g, why);
        });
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
            Msg.info(p, "§d" + s.info.name() + "§7: " + s.info.about());
            for (String line : s.info.how()) Msg.info(p, "§8» §7" + line);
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
            Game g = world == null ? null : games.get(world);
            if (!mayStart(sender)) Msg.err(sender, "Only staff can start and stop this.");
            else if (g == null) Msg.err(sender, "No challenge is chosen in this world." + (staff ? " /challenge opens the list." : ""));
            else if (sub.equals("start")) {
                String no = begin(g, sender.getName());
                if (no != null) Msg.err(sender, no);
                else if (!(sender instanceof Player)) Msg.ok(sender, "The challenge begins.");
            } else if (g.phase == Phase.WAITING) Msg.err(sender, "No challenge is running.");
            else {
                over(g, sender.getName() + " stopped the challenge.");
                if (!(sender instanceof Player)) Msg.ok(sender, "The challenge is over.");
            }
            return true;
        }
        if (sub.equals("pick")) {
            if (!(sender instanceof Player p)) Msg.err(sender, "Players type this in the game.");
            else if (mayPick(p, worlds.at(p))) picker(p, worlds.at(p));
            else if (staff && worldFor(p) != null) menu(p, worldFor(p));
            else Msg.err(sender, "You can choose while nothing is running in a Challenges world.");
            return true;
        }
        if (sub.equals("add") || sub.equals("remove")) {
            String world = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : worldFor(sender);
            Twist.Info twist = args.length > 1 ? Twists.find(args[1]) : null;
            if (!staff) Msg.err(sender, "You don't have permission.");
            else if (twist == null) Msg.err(sender, "Usage: /challenge add|remove <challenge> [world]");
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
            if (args.length < at) Msg.err(sender, "Usage: /challenge set <challenge,challenge|random|off> [world]");
            else if (world == null) Msg.err(sender, "Name a world too. See /worlds list.");
            else if (sub.equals("set")) worlds.twist(sender, world, args[1]);
            else roll(sender, world);
            return true;
        }
        if (sender instanceof Player p && staff && worldFor(p) != null) menu(p, worldFor(p));
        else if (games.isEmpty()) Msg.info(sender, "No world has a challenge right now.");
        for (Game g : games.values()) Msg.info(sender, "§f" + g.ground.name() + "§7: " + Twists.label(g.choice) + (g.phase == Phase.WAITING ? ", waiting for /challenge start" : ", running"));
        if (staff) Msg.info(sender, "Staff: /challenge start|stop | add|remove <challenge> [world] | set <random|off> [world] | roll [world] | list. /worlds create fun makes a world for it.");
        return true;
    }

    /** The world someone means who names none: where they stand, or the only one with a twist. */
    private String worldFor(CommandSender sender) {
        if (sender instanceof Player p && worlds.ids().contains(worlds.at(p))) return worlds.at(p);
        List<String> with = List.copyOf(games.keySet());
        return with.size() == 1 ? with.get(0) : null;
    }

    private void roll(CommandSender by, String world) {
        Show s = shows.get(key(world, Twists.RANDOM));
        if (s == null) {
            Msg.err(by, "No random challenge is running there. /challenge set random " + world + " and /challenge start begin one.");
            return;
        }
        end(s);
        Show now = begin(s.ground, null, s.info);
        if (now == null) return;
        meet(now);
        Msg.ok(by, "The new challenge: " + now.info.name() + ".");
    }

    /** Tick as many twists as you like; a click changes one and the menu stays open. */
    private void menu(Player p, String world) {
        MenuManager.open(p, MenuManager.paged("Challenges for this world", () -> {
            String choice = worlds.choice(world);
            List<MenuManager.Entry> out = new ArrayList<>();
            out.add(entry(p, world, Twists.OFF, "BARRIER", "Everything is as usual.", choice));
            out.add(entry(p, world, Twists.RANDOM, "ENDER_EYE", "A new challenge is drawn from time to time.", choice));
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

    /** Whoever comes into a Challenges world where nothing runs is asked what to play there. */
    private void offer(Player p) {
        String world = worlds.at(p);
        if (!settings.getBoolean("twists.pick-on-join") || !mayPick(p, world) || !Twists.RANDOM.equals(worlds.choice(world))) return;
        if (Bukkit.getOnlinePlayers().stream().anyMatch(other -> other != p && world.equals(worlds.at(other)))) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (clock != null && p.isOnline() && world.equals(worlds.at(p)) && mayPick(p, world)) picker(p, world);
        }, 60);
    }

    private boolean mayPick(Player p, String world) {
        Game g = games.get(world);
        return mayStart(p) && worlds.chaos(world) && (g == null || g.phase == Phase.WAITING);
    }

    private void picker(Player p, String world) {
        MenuManager.open(p, MenuManager.paged("What do you want to play?", () -> {
            List<MenuManager.Entry> out = new ArrayList<>();
            out.add(choose(p, world, Twists.RANDOM, "ENDER_EYE", "Surprise me: a new challenge from time to time."));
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
            if (!mayPick(p, world)) {
                Msg.err(p, "A challenge is running here now.");
                return;
            }
            worlds.twist(p, world, id);
            second(); // the challenge is known now
            Game g = games.get(world);
            String no = g == null ? null : begin(g, p.getName());
            if (no != null) Msg.info(p, no);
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
        if (!sender.hasPermission(ADMIN)) return args.length == 1 ? Lookup.matching(List.of("list", "start", "stop", "pick"), args) : List.of();
        if (args.length == 1) return Lookup.matching(List.of("list", "start", "stop", "pick", "add", "remove", "set", "roll"), args);
        if (args.length == 2 && (args[0].equalsIgnoreCase("add") || args[0].equalsIgnoreCase("remove"))) return Lookup.matching(Twists.here().stream().map(Twist.Info::id).toList(), args);
        if (args.length == 2 && args[0].equalsIgnoreCase("set")) return Lookup.matching(Twists.choicesHere(), args);
        if (args.length == 3 && !args[0].equalsIgnoreCase("roll") && !args[0].equalsIgnoreCase("list") || args.length == 2 && List.of("roll", "start", "stop").contains(args[0].toLowerCase(Locale.ROOT))) return Lookup.matching(worlds.ids(), args);
        return List.of();
    }
}
