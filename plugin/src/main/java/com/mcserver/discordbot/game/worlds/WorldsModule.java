package com.mcserver.discordbot.game.worlds;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.hub.HubModule;
import com.mcserver.discordbot.game.island.IslandsModule;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.plot.PlotsModule;
import com.mcserver.discordbot.game.teleport.SafeLocation;
import com.mcserver.discordbot.game.teleport.TeleportService;
import com.mcserver.discordbot.game.twist.Twist;
import com.mcserver.discordbot.game.twist.Twists;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.ModuleDefinition;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.SettingsService;
import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The {@code worlds} module: several game worlds on one server, made by command, each with its own features, rules and
 * items. {@code /worlds}. The features themselves know nothing of this: {@code WorldGate} and {@code CommandGate} ask
 * {@link #off} before they let a command or an event through. Worlds are never deleted. Main thread only.
 */
public final class WorldsModule implements Listener, CommandExecutor, TabCompleter {

    public static final String USE = "cubora.worlds";
    public static final String ADMIN = "cubora.worlds.admin";

    /** The launcher reads these; docs/WORLDS.md describes them. */
    private static final String JSON_HEAD = "Cubora worlds: ";
    private static final String JSON_WORLD = "Cubora world: ";
    private static final String DONE = "Cubora worlds done: ";
    private static final String FAILED = "Cubora worlds failed: ";

    private static final String PREFIX = WorldBook.PREFIX;
    private static final String MAP_USED = "map-used";
    private static final int DAY = 6000;
    private static final int MORNING = 1000;
    private static final int EVENING = 11500;
    /** Kept with a world: {@code new} until somebody comes in for the first time, {@code met} until somebody dies there. */
    private static final String FIRST_DAY = "first-day";
    /** Kept with a One Block world once somebody was asked whether everyone shares the block. */
    private static final String ASKED = "asked";
    private static final int SPAWN_SEARCH = 64;
    private static final int[][] WAYS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}};
    private static final List<String> STAFF = List.of("create", "set", "rename", "remove", "restore", "renew", "plain", "build", "json");

    /** What the hub needs to know of a world for its figure. */
    public record Door(String id, String name, String about, String look, String icon, String kind, String world) { }

    private record Answer(boolean ok, String text) {
        static Answer done(String text) {
            return new Answer(true, text);
        }

        static Answer failed(String text) {
            return new Answer(false, text);
        }
    }

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final ModuleManager modules;
    private final WorldStore store;
    private final WorldKeeper keeper;
    private final PlotsModule plots;
    private final IslandsModule islands;
    private final TeleportService teleports;
    private final AuditLog audit;
    private final WorldBook book;
    private final Confirm confirm = new Confirm();
    private final Builds builds;
    private final ModeTags tags = new ModeTags();
    private Function<Player, String> busy = p -> null;
    private Predicate<Player> inMatch = p -> false;
    private HubModule hub;
    private BukkitTask sweeper;
    /** Commands that wait until the world is there that is being made. */
    private final Deque<Runnable> waiting = new ArrayDeque<>();
    private boolean making;
    private Runnable closing = () -> { };
    private java.util.function.BiFunction<World, Player, Location> oneBlockSpawn = (w, p) -> w.getSpawnLocation().add(0.5, 0, 0.5);
    private boolean running;
    /** Some players may be missing in the player list of others. */
    private boolean listing;

    public WorldsModule(Plugin plugin, Database db, SettingsService settings, ModuleManager modules, WorldStore store, WorldKeeper keeper, PlotsModule plots, IslandsModule islands,
                        TeleportService teleports, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.modules = modules;
        this.store = store;
        this.keeper = keeper;
        this.plots = plots;
        this.islands = islands;
        this.teleports = teleports;
        this.audit = audit;
        this.builds = new Builds(plugin);
        this.book = new WorldBook(settings.registry()::requirements);
        keeper.rules(this::itemsOf, w -> running ? book.itemsOf(book.of(w)) : WorldBook.MAIN, this::startMode);
        modules.onStateChange((module, state) -> {
            // Switched on for the whole server while it is off in every world: then it is meant to work again.
            if (running && state == ModuleManager.State.RUNNING && WorldBook.FEATURES.contains(module) && book.offEverywhere(module)) {
                for (WorldBook.Entry e : book.all()) if (book.switchedOff(e.id()).contains(module)) feature(e, module, true);
            }
        });
    }

    /** @param busy why a player can't change worlds now, or null @param inMatch their items are kept aside in an arena */
    public void players(Function<Player, String> busy, Predicate<Player> inMatch) {
        this.busy = busy;
        this.inMatch = inMatch;
    }

    public void hub(HubModule hub) {
        this.hub = hub;
    }

    public void start() {
        store.load(book);
        if (book.main() == null) {
            WorldBook.Entry main = new WorldBook.Entry(WorldBook.MAIN, "Survival", WorldKind.SURVIVAL, Bukkit.getWorlds().get(0).getName(), false);
            store.save(main, 0);
            book.put(main);
            if (Bukkit.getOfflinePlayers().length == 0) remember(main, FIRST_DAY, "new");
        } else if (book.main().made() ? !ModeWorlds.folderExists(book.main().world()) : !book.main().world().equals(Bukkit.getWorlds().get(0).getName())) { // the owner gave the server another world
            WorldBook.Entry e = book.main();
            book.put(new WorldBook.Entry(e.id(), e.name(), e.kind(), Bukkit.getWorlds().get(0).getName(), e.removed()));
        }
        for (WorldBook.Entry e : book.open()) {
            if (e.made() && !load(e)) plugin.getLogger().warning("The world " + e.name() + " could not be loaded.");
            applyRules(e);
        }
        running = true;
        // Whatever kept a change of items from happening (death, a match, the database), it is made up for soon.
        sweeper = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) keeper.check(p);
            tags.show(settings.getBoolean("worlds.show-mode") && several() ? this::nameFor : p -> null);
            list(settings.getBoolean("worlds.tab-own-world"));
        }, 20, 20);
    }

    public void stop() {
        running = false;
        if (sweeper != null) sweeper.cancel();
        sweeper = null;
        confirm.clear();
        making = false;
        waiting.clear();
        builds.stop();
        tags.show(p -> null);
        list(false);
        if (!Bukkit.isStopping()) for (Player p : Bukkit.getOnlinePlayers()) keeper.check(p); // everyone gets their own items back
    }

    /** Who stands in the player list: everyone, or only who is in the same world. Who is hidden stays hidden. */
    private void list(boolean own) {
        if (!own && !listing) return;
        listing = own;
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (p == other || !p.canSee(other)) continue;
                boolean shown = !own || at(p).equals(at(other));
                if (shown == p.isListed(other)) continue;
                if (shown) p.listPlayer(other);
                else p.unlistPlayer(other);
            }
        }
    }

    /** Keeps something about a world that is no rule. */
    private void remember(WorldBook.Entry e, String key, String value) {
        book.rule(e.id(), key, value);
        db.async(() -> store.rule(e.id(), key, value));
    }

    /**
     * Time goes on in a world while nobody is there. Whoever comes in first still begins in the morning, and nobody
     * comes back from their first death into the dark.
     */
    private void firstDay(Player p, boolean died) {
        WorldBook.Entry e = book.of(p.getWorld().getName());
        String day = e == null ? null : book.rule(e.id(), FIRST_DAY);
        if (day == null || day.equals("done") || !died && !day.equals("new")) return;
        remember(e, FIRST_DAY, died ? "done" : "met");
        World w = Bukkit.getWorld(e.world());
        if (w == null || !is(w, GameRule.DO_DAYLIGHT_CYCLE)) return;
        if (!died || w.getTime() > EVENING) w.setTime(MORNING);
        if (!died) w.setStorm(false);
    }

    /** Staff who come into a new One Block world choose how it is played. It can be changed later. */
    private void askOneBlock(Player p) {
        WorldBook.Entry e = book.of(p.getWorld().getName());
        if (e == null || e.kind() != WorldKind.ONEBLOCK || !p.hasPermission(ADMIN) || !"no".equals(book.rule(e.id(), ASKED))) return;
        String set = "/worlds set " + e.id() + " " + WorldRule.ONEBLOCK.id() + " ";
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || !"no".equals(book.rule(e.id(), ASKED))) return;
            Msg.info(p, "How do you want to play " + e.name() + "? Now: " + (settings.getBoolean("oneblock.together") ? "one island for all" : "an island for each player") + ".");
            com.mcserver.discordbot.game.group.Clickable.button(p, "Everyone builds on the same island.", "[One island together]", set + "together");
            com.mcserver.discordbot.game.group.Clickable.button(p, "Every player gets a block and an island of their own.", "[An island each]", set + "own");
        }, 40);
    }

    // ---- what others ask

    /** Can this module be on in one world and off in another? */
    public static boolean perWorld(String module) {
        return WorldBook.FEATURES.contains(module);
    }

    /** Is this module off in this world? Always false while the worlds module is off. */
    public boolean off(String world, String module) {
        return running && book.off(world, module);
    }

    /** A world is being made, or one waits for its turn. */
    public boolean making() {
        return making || !waiting.isEmpty();
    }

    /** @param before called right before the server stands still for a new map */
    public void closing(Runnable before) {
        closing = before;
    }

    /** More than one world, so losing in one is no reason to keep someone off the server. */
    public boolean several() {
        return running && (book.open().size() > 1 || book.main().removed());
    }

    /** Whether the world with this id was closed. */
    public boolean closed(String id) {
        WorldBook.Entry e = running ? book.get(id) : null;
        return e != null && e.removed();
    }

    /** True where nothing threatens a player, so leaving for the lobby needs no waiting. */
    public boolean calm(Player p) {
        if (p.getGameMode() == GameMode.CREATIVE) return true;
        WorldBook.Entry e = running ? book.of(p.getWorld().getName()) : null;
        return e != null && (e.kind().creative || e.kind() == WorldKind.SKYBLOCK);
    }

    /** Part of a world that was closed. Nobody gets in there. */
    private boolean shut(World w) {
        if (!running) return false;
        for (WorldBook.Entry e : book.all()) if (e.removed() && e.worlds().contains(w.getName())) return true;
        return false;
    }

    /** Where someone goes who may not be where they are: the lobby, or else another open world. */
    private Location outside(WorldBook.Entry leaving) {
        Location lobby = hub != null && modules.state("hub") == ModuleManager.State.RUNNING ? hub.arrival() : null;
        if (lobby != null) return lobby;
        for (WorldBook.Entry e : book.open()) {
            if (leaving != null && e.id().equals(leaving.id())) continue;
            Location at = spawn(e);
            if (at != null) return at;
        }
        return Bukkit.getWorlds().get(0).getSpawnLocation().add(0.5, 0, 0.5);
    }

    /** True when this module looks after the items in the plot world. */
    public boolean keepsItems(World world) {
        return running && book.of(world.getName()) != null && book.of(world.getName()).kind() == WorldKind.PLOTS;
    }

    public boolean apart(Player a, Player b) {
        return running && !book.idOf(a.getWorld().getName()).equals(book.idOf(b.getWorld().getName()));
    }

    /** The spawn of the world the player is in, or null when that is the server's own. */
    public Location spawnFor(Player p) {
        WorldBook.Entry e = running ? book.of(p.getWorld().getName()) : null;
        return e == null || !e.made() ? null : spawn(e, p);
    }

    /** True when it was one of the made worlds, whose spawn is now here. */
    public boolean setSpawn(Player p) {
        if (spawnFor(p) == null) return false;
        WorldBook.Entry e = book.of(p.getWorld().getName());
        if (!p.getWorld().getName().equals(e.world())) return false;
        p.getWorld().setSpawnLocation(p.getLocation());
        return true;
    }

    /** Why a command is refused because it could carry items from one world to another, or null. */
    public String refusal(Player p, String command, String module) {
        boolean items = command.equalsIgnoreCase("collect") || module != null && (WorldKind.NOT_WITH_FREE_ITEMS.contains(module) || List.of("trade", "kits", "chestshops").contains(module));
        if (!items) return null;
        if (keeper.pending(p)) return "Your items are on their way. Try again in a moment.";
        if (!running || !command.equalsIgnoreCase("collect")) return null;
        WorldBook.Entry e = book.of(p.getWorld().getName());
        return e == null || e.kind().ownItems() ? "Not in this world. What waits for you stays safe." : null;
    }

    /** True when the player has the items that belong where they are, also while this module is off. */
    public boolean itemsReady(Player p) {
        return keeper.settled(p);
    }

    /** True in the server's first game world, and everywhere while this module is off. */
    public boolean inMain(Player p) {
        return !running || at(p).equals(WorldBook.MAIN);
    }

    /** Blocks around the spawn of a world that are protected there, or null when nobody chose it for this world. */
    public Integer protectedBlocks(String world) {
        WorldBook.Entry e = running ? book.of(world) : null;
        String stored = e == null ? null : book.rule(e.id(), WorldRule.SPAWN_PROTECTION.id());
        return stored == null || stored.equals("off") ? null : Integer.valueOf(stored);
    }

    private java.util.function.IntSupplier usualProtection = () -> 0;

    /** @param usual the blocks that are protected in worlds where nobody chose a number */
    public void usualProtection(java.util.function.IntSupplier usual) {
        usualProtection = usual;
    }

    /** What the world a player is in is called, or null while the server has only one. */
    public String placeName(Player p) {
        return several() ? nameFor(p) : null;
    }

    /** What stands behind a player's name in the player list. */
    private String nameFor(Player p) {
        if (inMatch.test(p)) return Msg.tr(null, "In a match");
        WorldBook.Entry e = book.of(p.getWorld().getName());
        return e == null ? Msg.tr(null, "Lobby") : e.name();
    }

    /** The worlds players can go to, for the hub's figures. Empty while there is only one. */
    public List<Door> doors() {
        if (!several()) return List.of();
        return book.open().stream().map(e -> new Door(e.id(), e.name(), e.kind().about, e.kind().look, e.kind().icon, e.kind().id(), e.world())).toList();
    }

    public int online(String id) {
        WorldBook.Entry e = book.get(id);
        if (e == null) return 0;
        int n = 0;
        for (Player p : Bukkit.getOnlinePlayers()) if (!inMatch.test(p) && book.of(p.getWorld().getName()) == e) n++;
        return n;
    }

    // ---- the settings of each world, for the menus in the game and on Discord

    /** @param locked it can't be changed here */
    public record FeatureView(String id, boolean on, boolean server, boolean locked) { }

    /** @param options empty for an on/off rule @param labels names to show for options, where they differ */
    public record RuleView(String id, String name, String about, List<String> options, Map<String, String> labels, String value) { }

    public record View(String id, String name, List<FeatureView> features, List<RuleView> rules) { }

    /** The open worlds with everything that can be set in each. Empty while this module is off. */
    public List<View> views() {
        return running ? book.open().stream().map(this::view).toList() : List.of();
    }

    private View view(WorldBook.Entry e) {
        List<FeatureView> features = WorldBook.FEATURES.stream()
                .map(m -> new FeatureView(m, works(e, m), modules.state(m) == ModuleManager.State.RUNNING, e.kind().locked(m) || m.equals(e.kind().needs))).toList();
        List<RuleView> rules = new ArrayList<>();
        for (WorldRule r : WorldRule.values()) {
            if (!r.fits(e.kind())) continue;
            Map<String, String> labels = new LinkedHashMap<>();
            if (r == WorldRule.ISLANDS) labels.putAll(Map.of("together", "One island together", "own", "Everyone their own"));
            if (r == WorldRule.ONEBLOCK) labels.putAll(Map.of("together", "One island together", "own", "An island for each player"));
            if (r == WorldRule.SPAWN_PROTECTION) for (String one : options(e, r)) labels.put(one, one.equals("off") ? "Off" : one + " blocks");
            if (r == WorldRule.TWIST) for (String one : options(r)) labels.put(one, Twists.label(one));
            String value = value(e, r);
            if (r == WorldRule.TWIST) labels.put(value, Twists.label(value)); // several twists have a name together
            rules.add(new RuleView(r.id(), r.label, r.about, r.options.isEmpty() ? List.of() : options(e, r), labels, value));
        }
        return new View(e.id(), e.name(), features, rules);
    }

    /** Switches a feature or sets a rule in one world, like {@code /worlds set}. The caller checks who may. */
    public ModuleManager.Result change(String id, String what, String value, String actor) {
        WorldBook.Entry e = running ? book.get(id) : null;
        Answer a = e == null || e.removed() ? Answer.failed("That world is not there any more.") : set(e, what, value, actor);
        return new ModuleManager.Result(a.ok(), a.text());
    }

    // ---- worlds that a module plays in

    /** A game world as the modules {@code twists} and {@code manhunt} see it: its id, name and the server worlds it has. */
    public record Ground(String id, String name, List<String> worlds) { }

    private static Ground ground(WorldBook.Entry e) {
        return new Ground(e.id(), e.name(), e.worlds());
    }

    /** The open worlds with a twist, each with the choice that was made for it. */
    public Map<Ground, String> twisted() {
        Map<Ground, String> out = new LinkedHashMap<>();
        if (running) {
            for (WorldBook.Entry e : book.open()) {
                String choice = value(e, WorldRule.TWIST);
                if (!choice.equals(Twists.OFF) && !book.offIn(e, "twists")) out.put(ground(e), choice);
            }
        }
        return out;
    }

    /** Whether this is a world made for Chaos Modes. */
    public boolean chaos(String id) {
        WorldBook.Entry e = running ? book.get(id) : null;
        return e != null && !e.removed() && e.kind() == WorldKind.FUN;
    }

    /** The open One Block worlds. */
    public List<Ground> oneBlock() {
        if (!running) return List.of();
        return book.open().stream().filter(e -> e.kind() == WorldKind.ONEBLOCK && !book.offIn(e, "oneblock")).map(WorldsModule::ground).toList();
    }

    /** What was chosen for the twists of a world; "off" for a world that is not there. */
    public String choice(String id) {
        WorldBook.Entry e = book.get(id);
        return e == null || e.removed() ? Twists.OFF : value(e, WorldRule.TWIST);
    }

    /** Chooses the twist of a world, like {@code /worlds set}. */
    public void twist(CommandSender by, String id, String choice) {
        WorldBook.Entry e = book.get(id);
        answer(by, e == null || e.removed() ? Answer.failed("There is no world called " + id + ". See /worlds list.") : set(e, WorldRule.TWIST.id(), choice, by.getName()));
    }

    /** The id of the game world the player is in, or {@code lobby}. */
    public String at(Player p) {
        return book.idOf(p.getWorld().getName());
    }

    public List<String> ids() {
        return book.open().stream().map(WorldBook.Entry::id).toList();
    }

    /** True when the player has the items of the world they are in, so those may be changed. */
    public boolean settled(Player p) {
        return running && keeper.settled(p);
    }

    /** The world for Manhunt, or null when there is none. */
    public Ground manhunt() {
        WorldBook.Entry e = running ? book.find(WorldKind.MANHUNT) : null;
        return e == null || e.removed() || Bukkit.getWorld(e.world()) == null ? null : ground(e);
    }

    /** Where someone arrives in a game world; null when it is not loaded. */
    public Location spawnOf(String id) {
        WorldBook.Entry e = book.get(id);
        return e == null ? null : spawn(e);
    }

    /** Remembers with the Manhunt world whether its map was played on. */
    public void mapUsed(boolean used) {
        WorldBook.Entry e = book.find(WorldKind.MANHUNT);
        if (e == null) return;
        String value = used ? "on" : "off";
        book.rule(e.id(), MAP_USED, value);
        db.async(() -> store.rule(e.id(), MAP_USED, value));
    }

    public boolean mapUsed() {
        WorldBook.Entry e = book.find(WorldKind.MANHUNT);
        return e != null && "on".equals(book.rule(e.id(), MAP_USED));
    }

    /**
     * Gives the Manhunt world a new map with another seed. The old one is unloaded and stays on the disk; its folders
     * are returned so that the caller can decide about them. Null when the new map could not be made.
     */
    public List<File> newManhuntMap(String actor) {
        WorldBook.Entry old = book.find(WorldKind.MANHUNT);
        int n = 2;
        while (ModeWorlds.folderExists(PREFIX + old.id() + "_" + n)) n++;
        WorldBook.Entry now = new WorldBook.Entry(old.id(), old.name(), old.kind(), PREFIX + old.id() + "_" + n, false);
        closing.run();
        if (!load(now)) return null;
        Location out = Bukkit.getWorlds().get(0).getSpawnLocation().add(0.5, 0, 0.5);
        List<File> folders = new ArrayList<>();
        save(now); // from here on the old map belongs to no made world
        applyRules(now);
        for (String name : old.worlds()) {
            World w = Bukkit.getWorld(name);
            if (w == null) continue;
            for (Player p : w.getPlayers()) p.teleport(out);
            File folder = w.getWorldFolder();
            if (Bukkit.unloadWorld(w, false)) folders.add(folder);
            else plugin.getLogger().warning("The world " + name + " stays loaded until the next restart.");
        }
        audit.record(actor, "worlds.newmap", now.id(), now.world());
        return folders;
    }

    // ---- items

    private String itemsOf(Player p) {
        if (!running) return WorldBook.MAIN;
        WorldBook.Entry e = book.of(p.getWorld().getName());
        if (settings.getBoolean("worlds.separate-items")) return book.itemsOf(e);
        return e != null && e.kind().ownItems() ? book.itemsOf(e) : WorldBook.MAIN; // free items never leave their world
    }

    private GameMode startMode(Player p) {
        WorldBook.Entry e = running ? book.of(p.getWorld().getName()) : book.main();
        boolean creative = e != null && (e.kind() == WorldKind.CREATIVE || e.kind() == WorldKind.PLOTS && settings.getBoolean("plots.creative"));
        GameMode normal = Bukkit.getDefaultGameMode();
        return creative ? GameMode.CREATIVE : e != null && !e.main() || normal == GameMode.SPECTATOR ? GameMode.SURVIVAL : normal;
    }

    // ---- the worlds themselves

    private boolean load(WorldBook.Entry e) {
        // Plots and islands load their own world while their module is on.
        if (!e.kind().many()) return Bukkit.getWorld(e.world()) != null;
        return load(e, null);
    }

    /** @param seed for a world that is made now; null for one by chance */
    private boolean load(WorldBook.Entry e, Long seed) {
        World over = e.kind() == WorldKind.ONEBLOCK && Bukkit.getWorld(e.world()) == null ? ModeWorlds.empty(e.world())
                : world(e.world(), World.Environment.NORMAL, e.kind() == WorldKind.CREATIVE, seed);
        if (over == null) return false;
        if (!e.kind().dimensions) return true;
        return world(e.worlds().get(1), World.Environment.NETHER, false, over.getSeed()) != null
                && world(e.worlds().get(2), World.Environment.THE_END, false, over.getSeed()) != null;
    }

    /**
     * Makes the maps of a new world with a pause between them. Each one stops the server for some seconds; all in one
     * go would be longer than Minecraft waits before it drops the connection of who is online.
     */
    private void make(WorldBook.Entry e, java.util.function.Consumer<Boolean> then) {
        making = true;
        closing.run();
        for (Player p : Bukkit.getOnlinePlayers()) Msg.info(p, "Making the world " + e.name() + ". The game stands still for 5 to 20 seconds.");
        List<java.util.function.BooleanSupplier> parts = new ArrayList<>();
        if (!e.kind().dimensions) parts.add(() -> load(e));
        else {
            parts.add(() -> world(e.world(), World.Environment.NORMAL, false, null) != null);
            parts.add(() -> world(e.worlds().get(1), World.Environment.NETHER, false, Bukkit.getWorld(e.world()).getSeed()) != null);
            parts.add(() -> world(e.worlds().get(2), World.Environment.THE_END, false, Bukkit.getWorld(e.world()).getSeed()) != null);
        }
        make(parts.iterator(), then);
    }

    private void make(java.util.Iterator<java.util.function.BooleanSupplier> parts, java.util.function.Consumer<Boolean> then) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!running) return;
            closing.run();
            boolean ok;
            try {
                ok = parts.next().getAsBoolean();
            } catch (RuntimeException e) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "A world could not be made", e);
                ok = false;
            }
            if (ok && parts.hasNext()) make(parts, then);
            else {
                then.accept(ok);
                next();
            }
        }, 5);
    }

    /** The next command that waited, once the server had time to breathe. */
    private void next() {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            making = false;
            while (!making && !waiting.isEmpty()) waiting.poll().run();
        }, 10);
    }

    private World world(String name, World.Environment environment, boolean flat, Long seed) {
        World loaded = Bukkit.getWorld(name);
        if (loaded != null) return loaded;
        WorldCreator how = new WorldCreator(name).environment(environment);
        if (flat) how.type(WorldType.FLAT).generateStructures(false);
        if (seed != null) how.seed(seed);
        try {
            how.keepSpawnLoaded(net.kyori.adventure.util.TriState.FALSE); // an empty world should cost no memory
        } catch (LinkageError ignored) {
            // Minecraft 1.21.9 and newer never keep it loaded.
        }
        return how.createWorld();
    }

    private Location spawn(WorldBook.Entry e) {
        return spawn(e, null);
    }

    /** @param p who arrives there, or null; where everyone has a place of their own it is theirs */
    private Location spawn(WorldBook.Entry e, Player p) {
        World w = Bukkit.getWorld(e.world());
        if (w == null) return null;
        if (e.kind() == WorldKind.ONEBLOCK) return oneBlockSpawn.apply(w, p);
        Location at = w.getSpawnLocation().add(0.5, 0, 0.5);
        Location safe = stand(w, at);
        // Lava, water or a hole: the spawn moves to dry land near by, once.
        for (int far = 8; safe == null && far <= SPAWN_SEARCH; far += 8) {
            for (int[] way : WAYS) {
                safe = stand(w, at.clone().add(way[0] * far, 0, way[1] * far));
                if (safe == null) continue;
                w.setSpawnLocation(safe);
                break;
            }
        }
        if (safe != null) return safe;
        Block top = w.getHighestBlockAt(at);
        return top.getType().isAir() ? at : top.getLocation().add(0.5, 1, 0.5);
    }

    /** A place to stand at this spot or on the ground above or below it, or null. */
    private static Location stand(World w, Location at) {
        Location safe = SafeLocation.adjust(at);
        if (safe != null) return safe;
        Location top = w.getHighestBlockAt(at).getLocation().add(0.5, 1, 0.5);
        return SafeLocation.isSafe(top) ? top : null;
    }

    private void applyRules(WorldBook.Entry e) {
        for (WorldRule r : WorldRule.values()) {
            String value = book.rule(e.id(), r.id());
            if (value != null) apply(e, r, value);
        }
    }

    private void apply(WorldBook.Entry e, WorldRule rule, String value) {
        boolean on = value.equals("on");
        for (String name : e.worlds()) {
            World w = Bukkit.getWorld(name);
            if (w == null) continue;
            boolean sky = w.getEnvironment() == World.Environment.NORMAL;
            switch (rule) {
                case PVP -> w.setPVP(on);
                case DIFFICULTY -> w.setDifficulty(Difficulty.valueOf(value.toUpperCase(Locale.ROOT)));
                case KEEP_INVENTORY -> w.setGameRule(GameRule.KEEP_INVENTORY, on);
                case MOB_DAMAGE -> w.setGameRule(GameRule.MOB_GRIEFING, on);
                case FALL_DAMAGE -> w.setGameRule(GameRule.FALL_DAMAGE, on);
                case ALWAYS_DAY -> {
                    if (!sky) continue;
                    w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, !on);
                    if (on) w.setTime(DAY);
                }
                case CLEAR_WEATHER -> {
                    if (!sky) continue;
                    w.setGameRule(GameRule.DO_WEATHER_CYCLE, !on);
                    if (on) w.setStorm(false);
                }
                case NETHER, END, MONSTERS, EXPLOSIONS, TWIST, ISLANDS, ONEBLOCK, SPAWN_PROTECTION -> { } // onSpawn, BlastGuard and the modules mainrules, twists, islands, oneblock and protection
            }
        }
    }

    /** What holds right now, also when it was never set here. */
    private String value(WorldBook.Entry e, WorldRule rule) {
        String stored = book.rule(e.id(), rule.id());
        if (rule == WorldRule.TWIST) return stored != null ? stored : Twists.OFF;
        if (rule == WorldRule.ONEBLOCK) return settings.getBoolean("oneblock.together") ? "together" : "own";
        if (rule == WorldRule.ISLANDS) return settings.getBoolean("islands.together") ? "together" : "own";
        if (rule == WorldRule.SPAWN_PROTECTION) {
            if (works(e, "protection")) return stored != null && !stored.equals("off") ? stored : usualProtection.getAsInt() == 0 ? "off" : String.valueOf(usualProtection.getAsInt());
            return e.made() || Bukkit.getSpawnRadius() <= 0 ? "off" : String.valueOf(Bukkit.getSpawnRadius()); // Minecraft's own, from server.properties
        }
        if (rule == WorldRule.NETHER || rule == WorldRule.END) return !mainRules() || settings.getBoolean("mainrules." + rule.id()) && !"off".equals(stored) ? "on" : "off";
        if (rule == WorldRule.EXPLOSIONS) return stored != null ? stored : e.kind().creative ? "off" : "on";
        World w = Bukkit.getWorld(e.world());
        if (w == null || rule == WorldRule.MONSTERS) return stored != null ? stored : rule == WorldRule.DIFFICULTY ? "normal" : "on";
        if (rule == WorldRule.DIFFICULTY) return w.getDifficulty().name().toLowerCase(Locale.ROOT);
        boolean on = switch (rule) {
            case PVP -> w.getPVP();
            case KEEP_INVENTORY -> is(w, GameRule.KEEP_INVENTORY);
            case MOB_DAMAGE -> is(w, GameRule.MOB_GRIEFING);
            case FALL_DAMAGE -> is(w, GameRule.FALL_DAMAGE);
            case ALWAYS_DAY -> !is(w, GameRule.DO_DAYLIGHT_CYCLE);
            default -> !is(w, GameRule.DO_WEATHER_CYCLE);
        };
        return on ? "on" : "off";
    }

    private boolean mainRules() {
        return modules.state("mainrules") == ModuleManager.State.RUNNING;
    }

    /** Whether the Nether or the End of the game world that {@code any} belongs to is open, going by the settings and the rules of that world. */
    public boolean sideOpen(World any, World.Environment side) {
        WorldRule rule = side == World.Environment.NETHER ? WorldRule.NETHER : WorldRule.END;
        WorldBook.Entry e = running ? book.of(any.getName()) : null;
        if (e == null) return !mainRules() || settings.getBoolean("mainrules." + rule.id());
        return !rule.fits(e.kind()) || value(e, rule).equals("on");
    }

    /** Whether this is the world for Manhunt, which has rules of its own. */
    public boolean isManhunt(String id) {
        WorldBook.Entry e = book.get(id);
        return e != null && e.kind() == WorldKind.MANHUNT;
    }

    /** @param spawn makes sure that the first block of a One Block world is there, and answers where to stand on it */
    public void oneBlockSpawn(java.util.function.BiFunction<World, Player, Location> spawn) {
        oneBlockSpawn = spawn;
    }

    private static boolean is(World w, GameRule<Boolean> rule) {
        return Boolean.TRUE.equals(w.getGameRuleValue(rule));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        boolean natural = switch (e.getSpawnReason()) {
            case NATURAL, REINFORCEMENTS, PATROL, RAID, VILLAGE_INVASION, JOCKEY, MOUNT, TRAP -> true;
            default -> false;
        };
        if (!natural || !(e.getEntity() instanceof Enemy)) return;
        WorldBook.Entry at = book.of(e.getLocation().getWorld().getName());
        if (at != null && "off".equals(book.rule(at.id(), WorldRule.MONSTERS.id()))) e.setCancelled(true);
    }

    /** Nothing explodes in such a world. */
    public boolean quiet(World world) {
        WorldBook.Entry e = running ? book.of(world.getName()) : null;
        return e != null && value(e, WorldRule.EXPLOSIONS).equals("off");
    }

    /** The first open world where a feature works, or null. */
    public String where(String module) {
        if (running) for (WorldBook.Entry e : book.open()) if (works(e, module)) return e.id();
        return null;
    }

    // ---- portals and death stay inside a world

    /** Where a portal leads in a made world. Null: nowhere, because the world has no such side. */
    private static Location through(WorldBook.Entry e, Location from, boolean end) {
        World.Environment side = from.getWorld().getEnvironment();
        if (!e.kind().dimensions) return null;
        World over = Bukkit.getWorld(e.world());
        if (end) {
            if (side == World.Environment.THE_END) return over == null ? null : over.getSpawnLocation();
            World to = Bukkit.getWorld(e.worlds().get(2));
            return to == null ? null : new Location(to, 100.5, 49, 0.5, 90, 0);
        }
        if (side == World.Environment.NETHER) return over == null ? null : new Location(over, from.getX() * 8, from.getY(), from.getZ() * 8, from.getYaw(), from.getPitch());
        World to = Bukkit.getWorld(e.worlds().get(1));
        return to == null ? null : new Location(to, from.getX() / 8, from.getY(), from.getZ() / 8, from.getYaw(), from.getPitch());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent e) {
        WorldBook.Entry at = book.of(e.getFrom().getWorld().getName());
        if (at == null || !at.made()) return;
        boolean end = e.getCause() == PlayerPortalEvent.TeleportCause.END_PORTAL;
        if (!end && e.getCause() != PlayerPortalEvent.TeleportCause.NETHER_PORTAL) return;
        Location to = through(at, e.getFrom(), end);
        if (to == null) {
            e.setCancelled(true);
            Msg.err(e.getPlayer(), "This world has no Nether and no End.");
        } else e.setTo(to);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(EntityPortalEvent e) {
        WorldBook.Entry at = book.of(e.getFrom().getWorld().getName());
        if (at == null || !at.made()) return;
        World goal = e.getTo() == null ? null : e.getTo().getWorld();
        boolean end = e.getFrom().getWorld().getEnvironment() == World.Environment.THE_END || goal != null && goal.getEnvironment() == World.Environment.THE_END;
        Location to = through(at, e.getFrom(), end);
        if (to == null) e.setCancelled(true);
        else e.setTo(to);
    }

    /** Also the way out of the End. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        WorldBook.Entry at = book.of(e.getPlayer().getWorld().getName());
        World to = e.getRespawnLocation().getWorld();
        if (inMatch.test(e.getPlayer())) return;
        if (e.getPlayer().isDead()) firstDay(e.getPlayer(), true);
        if (shut(to)) {
            e.setRespawnLocation(outside(null));
            return;
        }
        if (at == null || book.of(to.getName()) == at && !left(to)) return;
        Location spawn = spawn(at, e.getPlayer());
        if (spawn != null) e.setRespawnLocation(spawn);
    }

    /** The server's own first world after the main map was made anew: it can't be unloaded, so nobody is let in. */
    private boolean left(World w) {
        if (!book.main().made()) return false;
        String first = Bukkit.getWorlds().get(0).getName();
        return List.of(first, first + "_nether", first + "_the_end").contains(w.getName());
    }

    /** Homes, warps and everything else that still leads to the old map ends at the spawn of the new one. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (e.getTo() == null || inMatch.test(e.getPlayer())) return;
        if (shut(e.getTo().getWorld()) && !shut(e.getFrom().getWorld())) Msg.err(e.getPlayer(), "That world is closed.");
        else if (!shut(e.getTo().getWorld()) && !left(e.getTo().getWorld())) return;
        Location spawn = shut(e.getTo().getWorld()) || book.main().removed() ? outside(null) : spawn(book.main());
        if (spawn != null) e.setTo(spawn);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> { // whoever is brought to the lobby has not been here yet
            if (p.isOnline() && running && !inMatch.test(p)) firstDay(p, false);
        }, 40);
        if (!left(p.getWorld()) && !shut(p.getWorld())) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || !running || inMatch.test(p) || !left(p.getWorld()) && !shut(p.getWorld())) return;
            Location spawn = shut(p.getWorld()) || book.main().removed() ? outside(null) : spawn(book.main());
            if (spawn != null) p.teleport(spawn);
        });
    }

    /** Says where someone is now, unless the world's twist does that itself. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (!inMatch.test(p)) {
            firstDay(p, false);
            askOneBlock(p);
        }
        WorldBook.Entry now = book.of(p.getWorld().getName());
        if (now == null || now == book.of(e.getFrom().getName()) || !several() || inMatch.test(p) || !settings.getBoolean("worlds.show-mode")) return;
        if (!value(now, WorldRule.TWIST).equals(Twists.OFF) && works(now, "twists")) return;
        p.showTitle(Title.title(LegacyComponentSerializer.legacySection().deserialize("§a§l" + now.name()), LegacyComponentSerializer.legacySection().deserialize("§7" + Msg.tr(p, now.kind().about))));
    }

    // ---- going somewhere

    /** Brings a player into a world: to where they last were, or to its spawn. */
    public void go(Player p, String id) {
        WorldBook.Entry e = running ? book.get(id) : null;
        if (e == null || e.removed()) {
            Msg.err(p, "There is no world called " + id + ". See /worlds list.");
            return;
        }
        String no = inMatch.test(p) ? "Not during a match. /arena leave takes you out." : keeper.pending(p) ? "Your items are on their way. Try again in a moment." : busy.apply(p);
        if (no != null) {
            Msg.err(p, no);
            return;
        }
        if (Bukkit.getWorld(e.world()) == null) {
            Msg.err(p, "That world is not open right now.");
            return;
        }
        if (book.of(p.getWorld().getName()) == e) {
            Msg.info(p, "You are in " + e.name() + " already.");
            return;
        }
        if (e.kind() == WorldKind.SKYBLOCK && !islands.has(p.getUniqueId())) {
            p.performCommand("island create");
            return;
        }
        Tasks.db(plugin, db, () -> new WorldStore.Kept[] {store.kept(p.getUniqueId(), book.itemsOf(e))}, last -> {
            if (!p.isOnline() || !running) return;
            if (last == null) {
                Msg.err(p, "That did not work (database error). Try again.");
                return;
            }
            Location to = last[0] == null || last[0].place() == null ? null : last[0].place().toLocation();
            if (to != null && book.of(to.getWorld().getName()) != e) to = null;
            Location goal = to;
            if (goal == null) arrive(p, e, null);
            else goal.getWorld().getChunkAtAsync(goal).thenAccept(c -> Tasks.sync(plugin, () -> arrive(p, e, SafeLocation.adjust(goal))));
        });
    }

    private void arrive(Player p, WorldBook.Entry e, Location place) {
        if (!p.isOnline()) return;
        Location to = place;
        if (to == null && e.kind() == WorldKind.SKYBLOCK) {
            p.performCommand("island home");
            return;
        }
        if (to == null) to = spawn(e, p);
        if (to == null) return;
        if (book.of(p.getWorld().getName()) != null && !calm(p)) {
            teleports.teleport(p, to, "hub", e.name(), false, null);
            return;
        }
        teleports.cancel(p, null); // from the hub there is nothing to run away from
        p.teleportAsync(to).thenAccept(ok -> Tasks.sync(plugin, () -> {
            if (!Boolean.TRUE.equals(ok)) Msg.err(p, "The teleport was blocked.");
        }));
    }

    private void menu(Player p) {
        MenuManager.open(p, MenuManager.paged("Worlds", () -> {
            List<MenuManager.Entry> entries = new ArrayList<>();
            for (WorldBook.Entry e : book.open()) {
                Material icon = Material.matchMaterial(e.kind().icon);
                entries.add(new MenuManager.Entry(Items.make(icon == null ? Material.GRASS_BLOCK : icon, 1, "§a" + e.name(), List.of("§7" + e.kind().about, "§e" + online(e.id()) + " playing")), click -> {
                    MenuManager.close(p);
                    go(p, e.id());
                }));
            }
            return entries;
        }));
    }

    // ---- changing things

    /** Switches a feature for one world, in memory and on disk. */
    private void feature(WorldBook.Entry e, String module, boolean on) {
        book.set(e.id(), module, on);
        db.async(() -> store.feature(e.id(), module, on));
    }

    private void rule(WorldBook.Entry e, WorldRule r, String value) {
        if (r == WorldRule.ISLANDS) {
            settings.set("islands.together", String.valueOf(value.equals("together")), "worlds");
            return;
        }
        if (r == WorldRule.ONEBLOCK) {
            settings.set("oneblock.together", String.valueOf(value.equals("together")), "worlds");
            remember(e, ASKED, "yes");
            // Who is there already gets to the block that is theirs now.
            World w = Bukkit.getWorld(e.world());
            if (w != null) for (Player p : w.getPlayers()) if (!inMatch.test(p)) p.teleport(oneBlockSpawn.apply(w, p));
            return;
        }
        book.rule(e.id(), r.id(), value);
        db.async(() -> store.rule(e.id(), r.id(), value));
        apply(e, r, value);
    }

    private void save(WorldBook.Entry e) {
        book.put(e);
        long now = Instant.now().getEpochSecond();
        db.async(() -> store.save(e, now));
    }

    /** Commands and lives follow what is on in the world people stand in. */
    private void refresh() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.updateCommands();
            keeper.check(p);
            modulesSeePlayer.accept(p);
        }
    }

    private java.util.function.Consumer<Player> modulesSeePlayer = p -> { };

    /** Called for everyone online after the features of a world changed. */
    public void onChange(java.util.function.Consumer<Player> then) {
        this.modulesSeePlayer = then;
    }

    /**
     * Makes a feature work in a world. A module that was off on the whole server is switched on, and stays off in every
     * other world.
     */
    private Answer switchOn(WorldBook.Entry e, String module, String actor) {
        // Hearts and lives both count a player's deaths, claims and factions both own land: a world has one of each pair.
        String rival = switch (module) {
            case "hearts" -> "hardcore";
            case "hardcore" -> "hearts";
            case "claims" -> "factions";
            case "factions" -> "claims";
            default -> null;
        };
        if (rival != null) {
            if (rival.equals(e.kind().needs)) return Answer.failed(e.name() + " is made for " + settings.registry().module(rival).displayName() + ". The two can't be in one world.");
            feature(e, rival, false);
        }
        for (String one : book.withNeeds(module)) {
            ModuleDefinition def = settings.registry().module(one);
            if (WorldBook.FEATURES.contains(one) && e.kind().locked(one)) return Answer.failed(def.displayName() + " can't be on in " + e.name() + ": its items stay out of trade and other worlds.");
            if (modules.state(one) == ModuleManager.State.RUNNING) {
                if (WorldBook.FEATURES.contains(one)) feature(e, one, true);
                continue;
            }
            Map<String, Boolean> before = new HashMap<>();
            if (WorldBook.FEATURES.contains(one)) {
                for (WorldBook.Entry other : book.all()) {
                    before.put(other.id(), !book.switchedOff(other.id()).contains(one));
                    feature(other, one, other == e);
                }
            }
            ModuleManager.Result r = modules.setEnabled(one, true, actor);
            if (!r.ok()) {
                before.forEach((id, on) -> feature(book.get(id), one, on));
                return Answer.failed(r.message());
            }
        }
        return Answer.done(settings.registry().module(module).displayName() + " is on in " + e.name() + ".");
    }

    private Answer set(WorldBook.Entry e, String what, String text, String actor) {
        WorldRule rule = WorldRule.find(what);
        if (rule != null) {
            if (!rule.fits(e.kind())) return Answer.failed(rule.label + " does not matter in " + e.name() + ".");
            String value = rule.read(text);
            if (value == null) return Answer.failed("Use one of: " + (rule.options.isEmpty() ? "on, off" : String.join(", ", options(e, rule))) + ".");
            if (rule == WorldRule.TWIST) {
                for (String id : Twists.picked(value)) {
                    Twist.Info twist = Twists.find(id);
                    if (!twist.works()) return Answer.failed(twist.name() + " needs Minecraft " + twist.since() + " or newer.");
                }
                Answer needed = value.equals(Twists.OFF) ? null : switchOn(e, "twists", actor);
                if (needed != null && !needed.ok()) return needed;
                if (Twists.picked(value).contains(Twists.VOICES)) {
                    ModuleManager.Result sounds = modules.setEnabled("sounds", true, actor);
                    if (!sounds.ok()) return Answer.failed(sounds.message());
                }
            }
            if (rule == WorldRule.NETHER || rule == WorldRule.END) {
                if (!mainRules()) {
                    ModuleManager.Result needed = modules.setEnabled("mainrules", true, actor);
                    if (!needed.ok()) return Answer.failed(needed.message());
                }
                String key = "mainrules." + rule.id();
                if (value.equals("on") && !settings.getBoolean(key)) { // it was closed everywhere, and stays so in the others
                    for (WorldBook.Entry other : book.all()) if (other != e && rule.fits(other.kind())) rule(other, rule, "off");
                    settings.set(key, "true", actor);
                }
            }
            if (rule == WorldRule.SPAWN_PROTECTION) {
                if (!e.made()) Bukkit.setSpawnRadius(0); // Minecraft's own would come on top
                Answer needed = value.equals("off") ? set(e, "protection", "off", actor) : switchOn(e, "protection", actor);
                if (!needed.ok()) return needed;
            }
            rule(e, rule, value);
            audit.record(actor, "worlds.set", e.id(), rule.id() + " = " + value);
            return Answer.done(rule.label + " in " + e.name() + ": " + value + ".");
        }
        String module = what.toLowerCase(Locale.ROOT).replaceFirst("\\.enabled$", "");
        if (!WorldBook.FEATURES.contains(module)) {
            return Answer.failed(settings.registry().module(module) != null ? "This feature is for the whole server: /settings set " + module + ".enabled " + text
                    : "There is no feature or rule called " + what + ".");
        }
        Boolean on = WorldBook.onOff(text);
        if (on == null) return Answer.failed("Use one of: on, off.");
        Answer answer;
        if (on) answer = switchOn(e, module, actor);
        else {
            if (module.equals(e.kind().needs)) return Answer.failed(e.name() + " is made for this feature. /worlds remove " + e.id() + " closes the whole world.");
            feature(e, module, false);
            if (book.offEverywhere(module) && modules.state(module) == ModuleManager.State.RUNNING) modules.setEnabled(module, false, actor);
            answer = Answer.done(settings.registry().module(module).displayName() + " is off in " + e.name() + ".");
        }
        if (answer.ok()) audit.record(actor, "worlds.set", e.id(), module + " = " + (on ? "on" : "off"));
        refresh();
        return answer;
    }

    /** Also what holds now, when it is a number from the config file that is not in the list. */
    private List<String> options(WorldBook.Entry e, WorldRule rule) {
        if (rule != WorldRule.SPAWN_PROTECTION || rule.options.contains(value(e, rule))) return options(rule);
        List<String> out = new ArrayList<>(rule.options);
        out.add(value(e, rule));
        return out;
    }

    /** The options that work on this version of Minecraft. */
    private static List<String> options(WorldRule rule) {
        return rule == WorldRule.TWIST ? Twists.choicesHere() : rule.options;
    }

    /** Null when the answer comes later, because the maps are being made. */
    private Answer create(CommandSender by, String[] args) {
        String word = args.length < 2 ? "" : args[1];
        if (word.equalsIgnoreCase(WorldBook.LOBBY)) return lobby(by);
        WorldKind kind = WorldKind.find(word);
        if (kind == null) return Answer.failed("Choose a kind: " + String.join(", ", WorldKind.ids()) + ", lobby.");
        String id = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : kind == WorldKind.SURVIVAL ? "survival2" : kind.id();
        if (!WorldBook.validId(id)) return Answer.failed("Use 1 to 24 lower case letters, digits, - and _ for the world's id.");
        WorldBook.Entry there = book.get(id);
        if (there != null && there.kind() == kind) return there.removed() ? restore(there, by.getName()) : Answer.done(there.name() + " exists already.");
        if (there != null) return Answer.failed("There is already a world called " + id + ".");
        WorldBook.Entry single = kind.single() ? book.find(kind) : null;
        if (single != null) return Answer.failed("There can be only one world of this kind, and " + single.id() + " is it.");
        String name = args.length > 3 ? name(Lookup.rest(args, 3)) : args.length > 2 ? Character.toUpperCase(id.charAt(0)) + id.substring(1) : kind.label;
        if (name.isEmpty()) return Answer.failed("Use 1 to 32 characters for the name.");
        String world = switch (kind) {
            case PLOTS -> ModeWorlds.plots();
            case SKYBLOCK -> ModeWorlds.islands();
            default -> PREFIX + id;
        };
        if (kind.many() && ModeWorlds.folderExists(world)) return Answer.failed("There is already a folder called " + world + " on the server. Choose another id, or move it away first.");
        WorldBook.Entry e = new WorldBook.Entry(id, name, kind, world, false);
        // The module first: when it can't run there is no world to clean up.
        book.put(e);
        if (kind.needs != null) {
            Answer needed = switchOn(e, kind.needs, by.getName());
            if (!needed.ok()) {
                book.forget(id);
                db.async(() -> store.forget(id));
                return needed;
            }
        }
        if (kind.many()) {
            make(e, ok -> answer(by, created(by, e, ok ? null : "The world could not be created (see the server log).")));
            return null;
        }
        closing.run();
        return created(by, e, kind == WorldKind.PLOTS ? plots.makeWorld(by.getName()) : islands.makeWorld(by.getName()));
    }

    /** The maps are there, or could not be made. */
    private Answer created(CommandSender by, WorldBook.Entry e, String problem) {
        String id = e.id();
        WorldKind kind = e.kind();
        if (problem != null) {
            book.forget(id);
            db.async(() -> store.forget(id));
            return Answer.failed(problem);
        }
        save(e);
        for (String module : WorldBook.FEATURES) {
            if (module.equals(kind.needs)) continue;
            if (kind.without.contains(module) || WorldKind.MODES.contains(module)) feature(e, module, false);
        }
        World main = Bukkit.getWorlds().get(0);
        Map<String, String> rules = new HashMap<>(Map.of(WorldRule.DIFFICULTY.id(), main.getDifficulty().name().toLowerCase(Locale.ROOT)));
        if (is(main, GameRule.KEEP_INVENTORY) || mainRules() && settings.getBoolean("mainrules.keep-inventory")) rules.put(WorldRule.KEEP_INVENTORY.id(), "on"); // chosen for the server
        rules.putAll(kind.rules);
        rules.forEach((rule, value) -> rule(e, WorldRule.find(rule), value));
        remember(e, FIRST_DAY, "new");
        if (kind == WorldKind.ONEBLOCK) remember(e, ASKED, "no");
        audit.record(by.getName(), "worlds.create", id, kind.id());
        if (settings.getBoolean("worlds.lobby")) {
            Answer lobby = lobby(by);
            if (!lobby.ok()) plugin.getLogger().warning("The lobby was not made: " + lobby.text());
        }
        refresh();
        return Answer.done(e.name() + " is ready.");
    }

    private static String name(String text) {
        String name = text.replaceAll("[\\p{Cntrl}§&]", "").strip();
        return name.length() > 32 ? "" : name;
    }

    private Answer lobby(CommandSender by) {
        if (modules.state("hub") != ModuleManager.State.RUNNING) {
            ModuleManager.Result r = modules.setEnabled("hub", true, by.getName());
            if (!r.ok()) return Answer.failed(r.message());
        }
        String problem = hub.ensure(by);
        return problem != null ? Answer.failed(problem) : Answer.done(hub.ready() ? "The lobby stands already." : "The lobby is being built. This takes about a minute.");
    }

    private Answer remove(WorldBook.Entry e, CommandSender by) {
        if (e.removed()) return Answer.done(e.name() + " is removed already.");
        if (book.open().size() < 2) return Answer.failed(e.name() + " is the only open world. Make another one first.");
        if (by instanceof Player p && !confirm.check(p.getUniqueId(), "remove " + e.id())) {
            return Answer.failed("Everyone in " + e.name() + " is taken out. Its files stay, and /worlds restore " + e.id() + " opens it again. Type it again within 30 seconds to confirm.");
        }
        Location out = outside(e);
        for (String name : e.worlds()) {
            World w = Bukkit.getWorld(name);
            if (w != null) for (Player p : w.getPlayers()) if (!inMatch.test(p)) p.teleport(out);
        }
        save(e.removed(true));
        // The server's own first world always stays loaded.
        if (e.kind().many() && e.made()) {
            for (String name : e.worlds()) {
                World w = Bukkit.getWorld(name);
                if (w != null && !Bukkit.unloadWorld(w, true)) plugin.getLogger().warning("The world " + name + " stays loaded until the next restart.");
            }
        }
        if (e.kind().needs != null && (e.kind().single() || book.offEverywhere(e.kind().needs))) modules.setEnabled(e.kind().needs, false, by.getName());
        audit.record(by.getName(), "worlds.remove", e.id(), e.world());
        refresh();
        return Answer.done(e.name() + " is removed. Its files stay on the disk.");
    }

    /**
     * Starts a world from the beginning: a new map or the same one untouched, and nobody has items there. The old map
     * is unloaded and stays on the disk.
     */
    private Answer renew(WorldBook.Entry e, boolean same, CommandSender by) {
        if (e.removed()) return Answer.failed("That world is removed. /worlds restore " + e.id() + " opens it again.");
        if (e.kind() == WorldKind.MANHUNT) return Answer.failed("Every round of Manhunt gets a new map by itself.");
        if (e.kind() == WorldKind.PLOTS && !plots.unclaimed()) return Answer.failed("Somebody has a plot there, so the plots can't be started over. /plot delete gives a single one back.");
        if (by instanceof Player p && !confirm.check(p.getUniqueId(), "renew " + e.id())) {
            return Answer.failed("Everyone starts over in " + e.name() + (same ? " on the same map" : " on a new map") + ", without their items. The old map stays on the disk. Type it again within 30 seconds to confirm.");
        }
        int round = book.round(e.id()) + 1;
        if (e.kind() == WorldKind.SKYBLOCK) {
            Location out = Bukkit.getWorlds().get(0).getSpawnLocation().add(0.5, 0, 0.5);
            Location lobby = hub.arrival();
            for (Player p : Bukkit.getWorld(e.world()).getPlayers()) p.teleport(lobby != null ? lobby : out);
            islands.startOver();
            round(e, round);
        } else {
            World old = Bukkit.getWorld(e.world());
            if (old == null) return Answer.failed("That world is not open right now.");
            int n = 2;
            while (ModeWorlds.folderExists(PREFIX + e.id() + "_" + n)) n++;
            WorldBook.Entry now = new WorldBook.Entry(e.id(), e.name(), e.kind(), e.kind() == WorldKind.PLOTS ? ModeWorlds.nextPlots() : PREFIX + e.id() + "_" + n, false);
            if (by instanceof Player) Msg.info(by, "Making the world. The server pauses for 5 to 20 seconds.");
            closing.run();
            String problem = e.kind() == WorldKind.PLOTS ? plots.remake(by.getName()) : load(now, same ? old.getSeed() : null) ? null : "";
            if (problem != null) return Answer.failed("The world could not be created (see the server log).");
            for (int i = 0; i < e.worlds().size(); i++) copyRules(Bukkit.getWorld(e.worlds().get(i)), Bukkit.getWorld(now.worlds().get(i)));
            save(now);
            round(now, round);
            remember(now, FIRST_DAY, "new");
            if (e.kind() == WorldKind.ONEBLOCK) remember(now, ASKED, "no");
            applyRules(now);
            Location spawn = spawn(now);
            for (String name : e.worlds()) {
                World w = Bukkit.getWorld(name);
                if (w == null) continue;
                for (Player p : w.getPlayers()) if (!inMatch.test(p)) p.teleport(spawn);
                // The server's first world always stays loaded.
                if (e.made() && !Bukkit.unloadWorld(w, true)) plugin.getLogger().warning("The world " + name + " stays loaded until the next restart.");
            }
        }
        // Hearts and lives begin again too, unless another world counts them as well.
        String counts = e.kind() == WorldKind.LIFESTEAL || e.kind() == WorldKind.HARDCORE ? e.kind().needs : null;
        if (counts != null && book.open().stream().filter(o -> !book.offIn(o, counts)).count() == 1) {
            settings.set(counts + ".season", nextSeason(settings.get(counts + ".season")), by.getName());
        }
        audit.record(by.getName(), "worlds.renew", e.id(), same ? "same map" : "new map");
        refresh();
        return Answer.done(e.name() + " starts from the beginning.");
    }

    private void round(WorldBook.Entry e, int round) {
        String value = String.valueOf(round);
        book.rule(e.id(), WorldBook.ROUND, value);
        db.async(() -> store.rule(e.id(), WorldBook.ROUND, value));
    }

    static String nextSeason(String now) {
        try {
            return String.valueOf(Long.parseLong(now.strip()) + 1);
        } catch (NumberFormatException e) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(.{0,28}?)-(\\d{1,3})").matcher(now);
            return m.matches() ? m.group(1) + "-" + (Integer.parseInt(m.group(2)) + 1) : now.substring(0, Math.min(28, now.length())) + "-2";
        }
    }

    /** What was set in a world also holds in the one that takes its place. */
    @SuppressWarnings("unchecked")
    private static void copyRules(World from, World to) {
        if (from == null || to == null) return;
        to.setPVP(from.getPVP());
        to.setDifficulty(from.getDifficulty());
        for (String name : from.getGameRules()) {
            GameRule<Object> rule = (GameRule<Object>) GameRule.getByName(name);
            Object value = rule == null ? null : from.getGameRuleValue(rule);
            if (value != null) to.setGameRule(rule, value);
        }
    }

    /** Switches everything off in a world that Cubora adds to the game there. */
    private Answer plain(WorldBook.Entry e, String actor) {
        if (e.kind().needs != null || e.kind().creative) return Answer.failed(e.name() + " is made for its feature. Only a survival world can be plain Minecraft.");
        for (String module : WorldBook.FEATURES) feature(e, module, false);
        if (!e.made()) Bukkit.setSpawnRadius(0);
        for (String module : WorldBook.FEATURES) {
            if (book.offEverywhere(module) && modules.state(module) == ModuleManager.State.RUNNING) modules.setEnabled(module, false, actor);
        }
        audit.record(actor, "worlds.plain", e.id(), "");
        refresh();
        return Answer.done(e.name() + " is plain Minecraft now.");
    }

    /** Puts a building from a file at the spawn of a world, or makes it the lobby. Answers when it stands. */
    private void build(CommandSender by, String where, String file) {
        java.util.function.Consumer<Answer> then = a -> answer(by, a);
        if (file.isEmpty()) {
            List<String> files = builds.files();
            then.accept(Answer.failed("Usage: /worlds build <world|lobby> <file>. Files in plugins/Cubora/builds: " + (files.isEmpty() ? "none" : String.join(", ", files))));
            return;
        }
        if (where.equalsIgnoreCase(WorldBook.LOBBY)) {
            if (modules.state("hub") != ModuleManager.State.RUNNING || !hub.ready()) {
                then.accept(Answer.failed("There is no lobby yet, or it is still being built."));
                return;
            }
            if (file.equalsIgnoreCase("village")) {
                hub.village(by);
                then.accept(Answer.done("The village is the lobby again."));
                return;
            }
            if (!builds.busy()) Msg.info(by, "Building it. The server keeps running.");
            Location at = hub.nextOwn();
            builds.place(file, at, r -> {
                if (r.stand() == null) {
                    then.accept(Answer.failed(r.problem() == null || r.about() == null ? r.problem() : "The building has no safe place for players, so the lobby stays as it was."));
                    return;
                }
                hub.own(by, r.stand(), file);
                then.accept(Answer.done("Your lobby is ready: " + r.about() + ". /hub setspawn moves the place where players arrive."));
            });
            return;
        }
        WorldBook.Entry e = book.get(where);
        Location at = e == null || e.removed() ? null : spawn(e);
        if (at == null) {
            then.accept(Answer.failed("There is no world called " + where + ". See /worlds list."));
            return;
        }
        if (!e.kind().many() || e.kind() == WorldKind.MANHUNT) {
            then.accept(Answer.failed(e.name() + " has no spawn of its own to build at."));
            return;
        }
        if (by instanceof Player p && !confirm.check(p.getUniqueId(), "build " + e.id() + " " + file)) {
            then.accept(Answer.failed("This replaces what stands at the spawn of " + e.name() + ". Type it again within 30 seconds to confirm."));
            return;
        }
        if (!builds.busy()) Msg.info(by, "Building it. The server keeps running.");
        builds.place(file, at.clone().subtract(0, 1, 0), r -> {
            if (r.problem() != null) {
                then.accept(Answer.failed(r.problem()));
                return;
            }
            r.stand().getWorld().setSpawnLocation(r.stand());
            audit.record(by.getName(), "worlds.build", e.id(), file);
            then.accept(Answer.done("The spawn of " + e.name() + " is ready: " + r.about() + "."));
        });
    }

    private Answer restore(WorldBook.Entry e, String actor) {
        if (!e.removed()) return Answer.done(e.name() + " is open already.");
        WorldBook.Entry now = e.removed(false);
        book.put(now);
        if (now.kind().needs != null) {
            Answer needed = switchOn(now, now.kind().needs, actor);
            if (!needed.ok()) {
                book.put(e);
                return needed;
            }
        }
        closing.run();
        if (!load(now)) {
            book.put(e);
            return Answer.failed("The world could not be loaded (see the server log).");
        }
        save(now);
        applyRules(now);
        audit.record(actor, "worlds.restore", e.id(), e.world());
        refresh();
        return Answer.done(e.name() + " is open again.");
    }

    // ---- /worlds

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (STAFF.contains(sub)) {
            if (!sender.hasPermission(ADMIN)) Msg.err(sender, "You don't have permission.");
            else if (sub.equals("json")) json(sender);
            else if (making) waiting.add(() -> onCommand(sender, command, label, args));
            else if (sub.equals("build")) build(sender, args.length < 2 ? "" : args[1], Lookup.rest(args, 2));
            else answer(sender, staff(sender, sub, args));
            return true;
        }
        if (sender instanceof Player p && sub.isEmpty()) menu(p);
        else if (sub.isEmpty() || sub.equals("list")) list(sender);
        else if (sub.equals("info") && args.length == 2 && sender.hasPermission(ADMIN)) info(sender, args[1]);
        else if (sub.equals("go") && args.length == 2 && sender instanceof Player p) go(p, args[1]);
        else if (args.length == 1 && sender instanceof Player p && book.get(sub) != null) go(p, sub);
        else {
            Msg.info(sender, "/worlds shows the worlds, /worlds go <world> takes you there.");
            if (sender.hasPermission(ADMIN)) {
                Msg.info(sender, "Staff: /worlds create <kind> [id] [name] | info <world> | set <world> <feature or rule> <value> | rename <world> <name> | remove <world> | restore <world> | renew <world> new|same | plain <world> | build <world|lobby> <file>");
            }
        }
        return true;
    }

    private Answer staff(CommandSender by, String sub, String[] args) {
        if (sub.equals("create")) return create(by, args);
        WorldBook.Entry e = args.length < 2 ? null : book.get(args[1]);
        if (e == null) return Answer.failed(args.length < 2 ? "Name a world. See /worlds list." : "There is no world called " + args[1] + ". See /worlds list.");
        return switch (sub) {
            case "set" -> args.length != 4 ? Answer.failed("Usage: /worlds set <world> <feature or rule> <value>")
                    : e.removed() ? Answer.failed("That world is removed. /worlds restore " + e.id() + " opens it again.") : set(e, args[2], args[3], by.getName());
            case "rename" -> {
                String name = name(Lookup.rest(args, 2));
                if (name.isEmpty()) yield Answer.failed("Use 1 to 32 characters for the name.");
                save(e.named(name));
                hub.renamed(e.id(), name);
                audit.record(by.getName(), "worlds.rename", e.id(), name);
                yield Answer.done("The world is called " + name + " now.");
            }
            case "remove" -> remove(e, by);
            case "renew" -> args.length == 3 && (args[2].equalsIgnoreCase("new") || args[2].equalsIgnoreCase("same")) ? renew(e, args[2].equalsIgnoreCase("same"), by)
                    : Answer.failed("Usage: /worlds renew <world> new|same. New makes another map, same the one from the beginning.");
            case "plain" -> e.removed() ? Answer.failed("That world is removed. /worlds restore " + e.id() + " opens it again.") : plain(e, by.getName());
            default -> restore(e, by.getName());
        };
    }

    /** One line the launcher understands on the console, an ordinary message in the game. */
    private static void answer(CommandSender to, Answer a) {
        if (a == null) return;
        if (to instanceof ConsoleCommandSender) to.sendMessage((a.ok() ? DONE : FAILED) + a.text());
        else if (a.ok()) Msg.ok(to, a.text());
        else Msg.err(to, a.text());
    }

    private void list(CommandSender to) {
        for (WorldBook.Entry e : book.all()) {
            if (e.removed() && !to.hasPermission(ADMIN)) continue;
            Msg.info(to, "§f" + e.id() + "§7: " + e.name() + ", " + e.kind().label + ", " + (e.removed() ? "removed" : Bukkit.getWorld(e.world()) == null ? "not loaded" : online(e.id()) + " playing"));
        }
    }

    private void info(CommandSender to, String id) {
        WorldBook.Entry e = book.get(id);
        if (e == null) {
            Msg.err(to, "There is no world called " + id + ". See /worlds list.");
            return;
        }
        List<String> on = new ArrayList<>();
        List<String> off = new ArrayList<>();
        for (String module : WorldBook.FEATURES) (works(e, module) ? on : off).add(module);
        Msg.info(to, "§f" + e.name() + "§7 on: " + String.join(", ", on));
        Msg.info(to, "Off: " + String.join(", ", off));
        for (WorldRule r : WorldRule.values()) if (r.fits(e.kind())) Msg.info(to, r.id() + ": §f" + value(e, r));
    }

    private boolean works(WorldBook.Entry e, String module) {
        return modules.state(module) == ModuleManager.State.RUNNING && !book.offIn(e, module);
    }

    /** For the launcher. Every line is one complete JSON object after its heading. */
    /** What players call the world of this folder, or the folder's name when it is none of ours. */
    public String displayName(String world) {
        for (WorldBook.Entry e : book.all()) {
            if (e.world().equals(world)) return e.name();
        }
        return world.equals("cubora_hub") ? "Lobby" : world;
    }

    private void json(CommandSender to) {
        DataObject head = DataObject.empty();
        head.put("version", 1);
        head.put(WorldBook.LOBBY, modules.state("hub") != ModuleManager.State.RUNNING ? "none" : hub.ready() ? "ready" : hub.building() ? "building" : "none");
        head.put("count", book.all().size());
        DataArray kinds = DataArray.empty();
        for (WorldKind k : WorldKind.values()) {
            DataObject o = DataObject.empty();
            o.put("id", k.id());
            o.put("name", k.label);
            o.put("about", k.about);
            o.put("many", !k.single());
            o.put("exists", book.find(k) != null);
            kinds.add(o);
        }
        head.put("kinds", kinds);
        if (hub.isOwn()) head.put("ownLobby", true);
        to.sendMessage(JSON_HEAD + head);
        for (WorldBook.Entry e : book.all()) to.sendMessage(JSON_WORLD + json(e));
    }

    private DataObject json(WorldBook.Entry e) {
        World over = Bukkit.getWorld(e.world());
        DataObject o = DataObject.empty();
        o.put("id", e.id());
        o.put("name", e.name());
        o.put("kind", e.kind().id());
        o.put("main", e.main());
        o.put("loaded", over != null);
        o.put("removed", e.removed());
        o.put("online", online(e.id()));
        o.put("key", over == null ? "" : over.getKey().toString());
        DataArray worlds = DataArray.empty();
        e.worlds().forEach(worlds::add);
        o.put("worlds", worlds);
        View view = view(e);
        DataArray features = DataArray.empty();
        for (FeatureView v : view.features()) {
            ModuleDefinition def = settings.registry().module(v.id());
            DataObject f = DataObject.empty();
            f.put("id", v.id());
            f.put("name", def.displayName());
            f.put("about", def.description());
            f.put("on", v.on());
            f.put("server", v.server());
            if (v.locked()) f.put("locked", true);
            features.add(f);
        }
        o.put("features", features);
        DataArray rules = DataArray.empty();
        for (RuleView r : view.rules()) {
            DataObject f = DataObject.empty();
            f.put("id", r.id());
            f.put("name", r.name());
            f.put("about", r.about());
            f.put("type", r.options().isEmpty() ? "switch" : "choice");
            if (!r.options().isEmpty()) f.put("options", DataArray.fromCollection(r.options()));
            if (!r.labels().isEmpty()) {
                DataObject labels = DataObject.empty();
                r.labels().forEach(labels::put);
                f.put("labels", labels);
            }
            f.put("value", r.value());
            rules.add(f);
        }
        o.put("rules", rules);
        o.put("renew", (e.kind() != WorldKind.PLOTS || plots.unclaimed()) && e.kind() != WorldKind.MANHUNT);
        o.put("plain", e.kind().needs == null && !e.kind().creative);
        o.put("build", e.kind().many() && e.kind() != WorldKind.MANHUNT);
        return o;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean staff = sender.hasPermission(ADMIN);
        List<String> ids = book.all().stream().filter(e -> staff || !e.removed()).map(WorldBook.Entry::id).toList();
        if (args.length == 1) {
            List<String> out = new ArrayList<>(List.of("list", "go"));
            if (staff) out.addAll(List.of("create", "info", "set", "rename", "remove", "restore", "renew", "plain", "build"));
            return Lookup.matching(out, args);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && staff && sub.equals("create")) {
            List<String> out = new ArrayList<>(WorldKind.ids());
            out.add(WorldBook.LOBBY);
            return Lookup.matching(out, args);
        }
        if (args.length == 2 && staff && sub.equals("build")) {
            List<String> out = new ArrayList<>(ids);
            out.add(WorldBook.LOBBY);
            return Lookup.matching(out, args);
        }
        if (args.length == 3 && staff && sub.equals("build")) {
            List<String> out = new ArrayList<>(builds.files());
            if (args[1].equalsIgnoreCase(WorldBook.LOBBY)) out.add("village");
            return Lookup.matching(out, args);
        }
        if (args.length == 3 && staff && sub.equals("renew")) return Lookup.matching(List.of("new", "same"), args);
        if (args.length == 2 && (staff || sub.equals("go"))) return Lookup.matching(ids, args);
        if (!staff || !sub.equals("set")) return List.of();
        if (args.length == 3) {
            List<String> out = new ArrayList<>(WorldBook.FEATURES);
            for (WorldRule r : WorldRule.values()) out.add(r.id());
            return Lookup.matching(out, args);
        }
        WorldRule rule = args.length == 4 ? WorldRule.find(args[2]) : null;
        return args.length != 4 ? List.of() : Lookup.matching(rule == null || rule.options.isEmpty() ? List.of("on", "off") : options(rule), args);
    }
}
