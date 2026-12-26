package com.mcserver.discordbot.game.plot;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.mode.BlockJobs;
import com.mcserver.discordbot.game.mode.CreativeKeeper;
import com.mcserver.discordbot.game.mode.Grid;
import com.mcserver.discordbot.game.mode.LandGuard;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.teleport.TeleportService;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The {@code plots} module: a plot world where players claim plots, trust builders and reset their own plot. Roads and
 * free plots belong to nobody and cannot be built on. Plots are kept apart from land claims: they have their own
 * owners and trust lists. Resetting and deleting ask for confirmation and only touch that one plot.
 */
public final class PlotsModule extends LandGuard implements CommandExecutor, TabCompleter {

    public static final String ADMIN = "cubora.plots.admin";
    public static final String BYPASS = "cubora.plots.bypass";

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final PlotStore store;
    private final ModeWorlds worlds;
    private final TeleportService teleports;
    private final PlayerDirectory directory;
    private final AuditLog audit;
    private final BlockJobs jobs;
    private final Confirm confirm = new Confirm();
    private final Map<Grid.Cell, PlotStore.Plot> plots = new HashMap<>();
    private final Set<Grid.Cell> busy = new HashSet<>();
    private CreativeKeeper keeper;
    private java.util.function.Predicate<World> timed;
    private ModeWorlds.Layout layout;
    private boolean loaded;

    public PlotsModule(Plugin plugin, Database db, SettingsService settings, PlotStore store, ModeWorlds worlds, TeleportService teleports,
                       PlayerDirectory directory, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.worlds = worlds;
        this.teleports = teleports;
        this.directory = directory;
        this.audit = audit;
        this.jobs = new BlockJobs(plugin);
    }

    /** The keeper asks this module which world is creative, so it is attached after both exist. */
    public void keeper(CreativeKeeper keeper) {
        this.keeper = keeper;
    }

    /** True for the plot world while this module runs with {@code plots.creative} on. */
    public boolean creativeIn(World world) {
        return covers(world) && settings.getBoolean("plots.creative");
    }

    public void start() {
        loaded = false;
        layout = worlds.layout(ModeWorlds.Kind.PLOTS);
        if (layout != null && worlds.load(ModeWorlds.Kind.PLOTS, layout) == null) throw new IllegalStateException("the plot world could not be loaded");
        daylight();
        Tasks.db(plugin, db, store::all, all -> {
            if (all == null) {
                plugin.getLogger().warning("Plots could not be loaded; the plot world stays locked until the module is restarted.");
                return;
            }
            plots.clear();
            for (PlotStore.Plot p : all) plots.put(p.cell(), p);
            loaded = true;
        });
        for (Player p : Bukkit.getOnlinePlayers()) keeper.check(p);
    }

    public void stop() {
        jobs.stop();
        keeper.releaseAll();
        plots.clear();
        busy.clear();
        confirm.clear();
        forgetWarnings();
        layout = null;
        loaded = false;
    }

    /** Makes the plot world unless there is one. Null when it stands, or the reason it does not. */
    public String makeWorld(String actor) {
        if (layout != null) return null;
        int size = (int) settings.getInt("plots.size");
        int road = (int) settings.getInt("plots.road");
        String problem = worlds.create(ModeWorlds.Kind.PLOTS, size, road, Instant.now().getEpochSecond());
        if (problem != null) return problem;
        layout = worlds.layout(ModeWorlds.Kind.PLOTS);
        audit.record(actor, "plot-world", layout.world(), size + " + " + road);
        daylight();
        return null;
    }

    /** Whether nobody has a plot, so the plot world can be made anew. */
    public boolean unclaimed() {
        return loaded && plots.isEmpty() && busy.isEmpty();
    }

    /** Makes another plot world with the size and roads that are set now. Null when it stands, or the reason it does not. */
    public String remake(String actor) {
        if (layout == null || !unclaimed()) return "Somebody has a plot there.";
        int size = (int) settings.getInt("plots.size");
        int road = (int) settings.getInt("plots.road");
        String problem = worlds.remakePlots(size, road, Instant.now().getEpochSecond());
        if (problem != null) return problem;
        layout = worlds.layout(ModeWorlds.Kind.PLOTS);
        audit.record(actor, "plot-world", layout.world(), size + " + " + road);
        return null;
    }

    /** Daylight for building. With the worlds module it is a rule of that world instead. */
    private void daylight() {
        World world = world();
        if (world == null || timed != null && timed.test(world)) return;
        boolean day = settings.getBoolean("plots.always-day");
        world.setGameRule(org.bukkit.GameRule.DO_DAYLIGHT_CYCLE, !day);
        if (day) world.setTime(6000);
    }

    /** @param own whether somebody else decides about the time of a world */
    public void daylight(java.util.function.Predicate<World> own) {
        timed = own;
    }

    // ---- protection

    @Override
    protected boolean covers(World world) {
        return layout != null && world.getName().equals(layout.world());
    }

    @Override
    protected Object region(World world, int x, int z) {
        return Grid.plotAt(x, z, layout.size(), layout.gap());
    }

    private Grid.Cell cell(Location at) {
        return Grid.plotAt(at.getBlockX(), at.getBlockZ(), layout.size(), layout.gap());
    }

    @Override
    protected boolean mayBuild(Player player, Location at) {
        if (!loaded) return false;
        Grid.Cell cell = cell(at);
        if (cell != null && busy.contains(cell)) return false;
        if (player.hasPermission(BYPASS)) return true;
        PlotStore.Plot p = cell == null ? null : plots.get(cell);
        return p != null && (p.owner().equals(player.getUniqueId()) || p.trusted().containsKey(player.getUniqueId()));
    }

    @Override
    protected boolean mayUse(Player player, Location at) {
        return settings.getBoolean("plots.visitors-use") || mayBuild(player, at);
    }

    @Override
    protected String refusal(Player player, Location at) {
        if (!loaded) return "Plots are still loading; try again in a moment.";
        Grid.Cell cell = cell(at);
        if (cell == null) return "This is a road.";
        if (busy.contains(cell)) return "This plot is being reset.";
        PlotStore.Plot p = plots.get(cell);
        return p == null ? "This plot is free. /plot claim makes it yours." : "This plot belongs to " + p.ownerName() + ".";
    }

    /** Nothing crosses a road in either direction. */
    @Override
    protected boolean spreads(Object from, Object to) {
        return from != null && from.equals(to);
    }

    @Override
    protected boolean mayFight(Player attacker, Player victim) {
        return false;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPortal(PlayerPortalEvent e) {
        if (covers(e.getFrom().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onEntityPortal(EntityPortalEvent e) {
        if (covers(e.getFrom().getWorld())) e.setCancelled(true);
    }

    // ---- commands

    private World world() {
        return layout == null ? null : Bukkit.getWorld(layout.world());
    }

    private List<PlotStore.Plot> owned(UUID owner) {
        List<PlotStore.Plot> out = new ArrayList<>();
        for (PlotStore.Plot p : plots.values()) if (p.owner().equals(owner)) out.add(p);
        out.sort(java.util.Comparator.comparingLong(PlotStore.Plot::createdAt).thenComparingInt(p -> p.cell().x()).thenComparingInt(p -> p.cell().z()));
        return out;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("admin")) {
            admin(sender, args);
            return true;
        }
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have plots.");
            return true;
        }
        if (world() == null) {
            Msg.err(player, "There is no plot world yet." + (player.hasPermission(ADMIN) ? " Make it with /plot admin createworld." : ""));
            return true;
        }
        if (!loaded) {
            Msg.err(player, "Plots are still loading; try again in a moment.");
            return true;
        }
        switch (sub) {
            case "claim" -> {
                Grid.Cell here = covers(player.getWorld()) ? cell(player.getLocation()) : null;
                if (here == null) Msg.err(player, "Stand on a free plot first, or use /plot auto.");
                else claim(player, here, false);
            }
            case "auto" -> {
                int n = 0;
                while (plots.containsKey(Grid.spiral(n)) || busy.contains(Grid.spiral(n))) n++;
                claim(player, Grid.spiral(n), true);
            }
            case "home", "h" -> home(player, player.getUniqueId(), player.getName(), args, 1);
            case "visit", "v" -> {
                if (args.length < 2) Msg.info(player, "Usage: /plot visit <player> [number]");
                else Lookup.player(plugin, db, directory, player, args[1], who -> home(player, who.uuid(), who.name(), args, 2));
            }
            case "list" -> list(player);
            case "info" -> info(player);
            case "trust", "untrust" -> trust(player, args, sub.equals("trust"));
            case "reset", "delete" -> wipe(player, sub.equals("delete"));
            default -> {
                Msg.info(player, "/plot auto | claim | home [number] | visit <player> [number] | list | info | trust <player> | untrust <player> | reset | delete");
                if (player.hasPermission(ADMIN)) Msg.info(player, "/plot admin createworld | setowner <player>");
            }
        }
        return true;
    }

    private void claim(Player player, Grid.Cell cell, boolean go) {
        int max = (int) settings.getInt("plots.max");
        int have = owned(player.getUniqueId()).size();
        if (have >= max && !player.hasPermission(ADMIN)) {
            Msg.err(player, "You already have " + have + (have == 1 ? " plot" : " plots") + ", the most you may own.");
            return;
        }
        PlotStore.Plot taken = plots.get(cell);
        if (taken != null || busy.contains(cell)) {
            Msg.err(player, taken == null ? "This plot is being reset." : "This plot belongs to " + taken.ownerName() + ".");
            return;
        }
        PlotStore.Plot plot = new PlotStore.Plot(cell, player.getUniqueId(), player.getName(), Instant.now().getEpochSecond(), new HashMap<>());
        plots.put(cell, plot);
        Tasks.db(plugin, db, () -> store.add(plot), ok -> {
            if (!Boolean.TRUE.equals(ok)) {
                plots.remove(cell, plot);
                Msg.err(player, "Could not claim that plot (database error). Nothing was changed.");
                return;
            }
            Msg.ok(player, "Plot " + cell.x() + "," + cell.z() + " is yours. /plot trust <player> lets friends build.");
            if (go) go(player, plot);
        });
    }

    private void go(Player player, PlotStore.Plot plot) {
        World world = world();
        if (world == null) return;
        int pitch = layout.size() + layout.gap();
        // On the road in front of the plot, looking at it: always free, whatever was built.
        Location at = new Location(world, plot.cell().x() * pitch + layout.size() / 2.0, ModeWorlds.GROUND + 1, plot.cell().z() * pitch - 1.5, 0, 0);
        teleports.teleport(player, at, "home", "the plot", false, null);
    }

    private void home(Player player, UUID owner, String name, String[] args, int numberAt) {
        List<PlotStore.Plot> mine = owned(owner);
        int n = 1;
        if (args.length > numberAt) {
            try {
                n = Integer.parseInt(args[numberAt]);
            } catch (NumberFormatException e) {
                n = -1;
            }
        }
        boolean own = owner.equals(player.getUniqueId());
        if (mine.isEmpty()) Msg.err(player, own ? "You have no plot. /plot auto finds you one." : name + " has no plot.");
        else if (n < 1 || n > mine.size()) Msg.err(player, "Choose a number from 1 to " + mine.size() + ".");
        else go(player, mine.get(n - 1));
    }

    private void list(Player player) {
        List<PlotStore.Plot> mine = owned(player.getUniqueId());
        if (mine.isEmpty()) {
            Msg.info(player, "You have no plot. /plot auto finds you one.");
            return;
        }
        int n = 0;
        for (PlotStore.Plot p : mine) Msg.raw(player, "§7" + ++n + ". §fPlot " + p.cell().x() + "," + p.cell().z() + " §7- trusted: "
                + (p.trusted().isEmpty() ? "nobody" : String.join(", ", p.trusted().values())));
    }

    private PlotStore.Plot here(Player player) {
        Grid.Cell cell = covers(player.getWorld()) ? cell(player.getLocation()) : null;
        PlotStore.Plot p = cell == null ? null : plots.get(cell);
        if (p == null) Msg.err(player, "Stand on a claimed plot first.");
        return p;
    }

    private PlotStore.Plot mineHere(Player player) {
        PlotStore.Plot p = here(player);
        if (p != null && !p.owner().equals(player.getUniqueId()) && !player.hasPermission(ADMIN)) {
            Msg.err(player, "This plot belongs to " + p.ownerName() + ".");
            return null;
        }
        return p;
    }

    private void info(Player player) {
        PlotStore.Plot p = here(player);
        if (p != null) Msg.info(player, "Plot " + p.cell().x() + "," + p.cell().z() + " belongs to " + p.ownerName() + ". Trusted: "
                + (p.trusted().isEmpty() ? "nobody" : String.join(", ", p.trusted().values())) + ".");
    }

    private void trust(Player player, String[] args, boolean add) {
        if (args.length != 2) {
            Msg.info(player, "Usage: /plot " + (add ? "trust" : "untrust") + " <player>");
            return;
        }
        PlotStore.Plot p = mineHere(player);
        if (p == null) return;
        Lookup.player(plugin, db, directory, player, args[1], who -> {
            if (plots.get(p.cell()) != p) {
                Msg.err(player, "That plot changed meanwhile. Try again.");
            } else if (who.uuid().equals(p.owner())) {
                Msg.err(player, who.name() + " owns this plot.");
            } else if (add) {
                p.trusted().put(who.uuid(), who.name());
                db.async(() -> store.trust(p.cell(), who.uuid(), who.name()));
                Msg.ok(player, who.name() + " may now build on this plot.");
            } else if (p.trusted().remove(who.uuid()) == null) {
                Msg.err(player, who.name() + " was not trusted here.");
            } else {
                db.async(() -> store.untrust(p.cell(), who.uuid()));
                Msg.ok(player, who.name() + " can no longer build on this plot.");
            }
        });
    }

    private void wipe(Player player, boolean giveUp) {
        PlotStore.Plot p = mineHere(player);
        if (p == null) return;
        Grid.Cell cell = p.cell();
        if (busy.contains(cell)) {
            Msg.err(player, "This plot is already being reset.");
            return;
        }
        if (!confirm.check(player.getUniqueId(), (giveUp ? "delete " : "reset ") + cell)) {
            Msg.info(player, "This removes everything built on plot " + cell.x() + "," + cell.z() + (p.owner().equals(player.getUniqueId()) ? "" : " of " + p.ownerName())
                    + (giveUp ? " and gives the plot up" : "") + ". It cannot be undone. Type it again within 30 seconds to confirm.");
            return;
        }
        World world = world();
        if (world == null) return;
        if (!p.owner().equals(player.getUniqueId())) audit.record(player.getName(), giveUp ? "plot-delete" : "plot-reset", p.ownerName(), "plot " + cell.x() + "," + cell.z());
        busy.add(cell);
        if (giveUp) {
            plots.remove(cell);
            db.async(() -> store.remove(cell));
        }
        int size = layout.size();
        int road = layout.gap();
        int style = layout.style();
        int minX = cell.x() * (size + road);
        int minZ = cell.z() * (size + road);
        Msg.info(player, "Resetting the plot...");
        jobs.columns(world, minX, minZ, minX + size - 1, minZ + size - 1, (x, y, z) -> ModeWorlds.original(x, y, z, size, road, style), () -> {
            busy.remove(cell);
            if (player.isOnline()) Msg.ok(player, giveUp ? "The plot is free again." : "The plot is clean.");
        });
    }

    private void admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        String sub = args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT);
        if (sub.equals("createworld")) {
            int size = (int) settings.getInt("plots.size");
            int road = (int) settings.getInt("plots.road");
            if (!confirm.check(sender.getName(), "createworld")) {
                Msg.info(sender, "This makes a new world with plots of " + size + " blocks and roads of " + road
                        + ". The size is /settings set plots.size, and it can only be changed while nobody has a plot. The server pauses for a few seconds. Type it again within 30 seconds to confirm.");
                return;
            }
            String problem = layout != null ? "That world already exists." : makeWorld(sender.getName());
            if (problem != null) {
                Msg.err(sender, problem);
                return;
            }
            Msg.ok(sender, "The plot world is ready. Players start with /plot auto.");
        } else if (sub.equals("setowner") && args.length == 3 && sender instanceof Player player) {
            PlotStore.Plot p = here(player);
            if (p == null) return;
            Lookup.player(plugin, db, directory, sender, args[2], who -> {
                if (plots.get(p.cell()) != p) return;
                plots.put(p.cell(), new PlotStore.Plot(p.cell(), who.uuid(), who.name(), p.createdAt(), new HashMap<>()));
                db.async(() -> store.setOwner(p.cell(), who.uuid(), who.name()));
                audit.record(sender.getName(), "plot-owner", who.name(), "plot " + p.cell().x() + "," + p.cell().z() + ", was " + p.ownerName());
                Msg.ok(sender, "The plot now belongs to " + who.name() + ".");
            });
        } else {
            Msg.info(sender, "/plot admin createworld | setowner <player>");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(List.of("auto", "claim", "home", "visit", "list", "info", "trust", "untrust", "reset", "delete"));
            if (sender.hasPermission(ADMIN)) out.add("admin");
        } else if (args[0].equalsIgnoreCase("admin") && sender.hasPermission(ADMIN)) {
            if (args.length == 2) out.addAll(List.of("createworld", "setowner"));
            else if (args.length == 3) out.addAll(Lookup.onlineNames());
        } else if (args.length == 2 && List.of("visit", "trust", "untrust").contains(args[0].toLowerCase(Locale.ROOT))) out.addAll(Lookup.onlineNames());
        return Lookup.matching(out, args);
    }
}
