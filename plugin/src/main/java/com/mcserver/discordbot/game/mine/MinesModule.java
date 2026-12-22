package com.mcserver.discordbot.game.mine;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.mode.BlockJobs;
import com.mcserver.discordbot.game.teleport.TeleportService;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.hook.Outside;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Names;
import com.mcserver.discordbot.game.util.Places;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The {@code mines} module (Prison): boxes of ore that refill, a ladder of mine ranks players buy with money, and
 * prestige. These ranks only open mines; they are separate from ranks.yml and never change a permission. A mine
 * refills when enough of it is mined or on its timer, and only if something was mined since; players inside are
 * moved out first.
 */
public final class MinesModule implements Listener, CommandExecutor, TabCompleter {

    public static final String ADMIN = "minecord.mines.admin";

    private static final List<String> STAFF = List.of("pos1", "pos2", "selection", "create", "delete", "fill", "rank", "timer", "setspawn", "refill", "info", "setrank", "help");

    private static final class State {
        MineStore.Mine mine;
        Map<String, Integer> fill;
        long broken;
        long refilledAt = System.currentTimeMillis();
        boolean refilling;
    }

    private final Plugin plugin;
    private final Outside outside;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final MineStore store;
    private final TeleportService teleports;
    private final PlayerDirectory directory;
    private final AuditLog audit;
    private final BlockJobs jobs;
    private final Confirm confirm = new Confirm();
    private final Map<String, State> mines = new TreeMap<>();
    private final Map<UUID, MineStore.Standing> standings = new HashMap<>();
    private final Map<UUID, Location[]> corners = new HashMap<>();
    private final Map<UUID, Long> warned = new HashMap<>();
    private final Set<UUID> busy = new HashSet<>();
    private List<MineRules.Rank> ladder = List.of();
    private BukkitTask timer;

    public MinesModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, MineStore store, TeleportService teleports,
                       PlayerDirectory directory, AuditLog audit, Outside outside) {
        this.outside = outside;
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
        this.teleports = teleports;
        this.directory = directory;
        this.audit = audit;
        this.jobs = new BlockJobs(plugin);
    }

    public void start() {
        reload();
        Tasks.db(plugin, db, store::all, all -> {
            if (all == null) {
                plugin.getLogger().warning("Mines could not be loaded.");
                return;
            }
            mines.clear();
            for (MineStore.Mine m : all) put(m);
        });
        for (Player p : Bukkit.getOnlinePlayers()) load(p);
        timer = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 200L, 200L);
    }

    public void reload() {
        List<String> problems = new ArrayList<>();
        ladder = MineRules.ladder(config.strings("mines.ladder"), problems);
        for (String line : problems) plugin.getLogger().warning("Mine rank line skipped: " + line);
    }

    public void stop() {
        if (timer != null) timer.cancel();
        timer = null;
        jobs.stop();
        mines.clear();
        standings.clear();
        corners.clear();
        warned.clear();
        busy.clear();
        confirm.clear();
    }

    private void put(MineStore.Mine m) {
        State s = mines.computeIfAbsent(m.name(), k -> new State());
        s.mine = m;
        s.fill = MineRules.fill(m.fill(), MinesModule::isBlock);
        if (s.fill == null) {
            s.fill = Map.of("STONE", 1);
            plugin.getLogger().warning("Mine " + m.name() + " has a filling this server cannot read; it uses stone.");
        }
    }

    private static boolean isBlock(String name) {
        Material m = Material.matchMaterial(name);
        return m != null && m.isBlock() && !m.isAir();
    }

    private void load(Player player) {
        UUID uuid = player.getUniqueId();
        Tasks.db(plugin, db, () -> store.standing(uuid), s -> { if (s != null && Bukkit.getPlayer(uuid) != null) standings.put(uuid, s); });
    }

    // ---- mining and refilling

    private State at(Block b) {
        for (State s : mines.values()) if (s.mine.contains(b.getWorld().getName(), b.getX(), b.getY(), b.getZ())) return s;
        return null;
    }

    private boolean open(Player player, MineStore.Mine mine) {
        if (mine.rank().isEmpty() || player.hasPermission(ADMIN)) return true;
        int needed = MineRules.tier(ladder, mine.rank());
        MineStore.Standing s = standings.get(player.getUniqueId());
        return needed >= 0 && s != null && s.tier() >= needed;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        State s = at(e.getBlock());
        if (s == null) return;
        if (s.refilling) {
            e.setCancelled(true);
        } else if (!open(e.getPlayer(), s.mine)) {
            e.setCancelled(true);
            warn(e.getPlayer(), "This mine opens at rank " + s.mine.rank() + ". See /rankup.");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBroken(BlockBreakEvent e) {
        State s = at(e.getBlock());
        if (s != null) s.broken++;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        State s = at(e.getBlock());
        if (s == null || e.getPlayer().hasPermission(ADMIN)) return;
        e.setCancelled(true);
        warn(e.getPlayer(), "You can't place blocks in a mine.");
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> at(b) != null);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> at(b) != null);
    }

    private void warn(Player p, String text) {
        long now = System.currentTimeMillis();
        Long last = warned.get(p.getUniqueId());
        if (last != null && now - last < 2000) return;
        warned.put(p.getUniqueId(), now);
        Msg.err(p, text);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        load(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        standings.remove(id);
        corners.remove(id);
        warned.remove(id);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        long percent = settings.getInt("mines.refill-percent");
        for (State s : mines.values()) {
            if (s.refilling || s.broken == 0) continue;
            boolean due = s.mine.minutes() > 0 && now - s.refilledAt >= s.mine.minutes() * 60_000L;
            if (due || MineRules.emptied(s.broken, s.mine.volume(), percent)) refill(s);
        }
    }

    private void refill(State s) {
        MineStore.Mine m = s.mine;
        World world = Bukkit.getWorld(m.world());
        if (world == null || s.refilling) return;
        s.refilling = true;
        moveOut(world, m);
        Map<String, Material> materials = new HashMap<>();
        for (String name : s.fill.keySet()) materials.put(name, Material.matchMaterial(name));
        Map<String, Integer> fill = s.fill;
        jobs.box(world, m.x1(), m.y1(), m.z1(), m.x2(), m.y2(), m.z2(), (x, y, z) -> materials.get(MineRules.pick(fill, ThreadLocalRandom.current().nextDouble())), () -> {
            s.refilling = false;
            s.broken = 0;
            s.refilledAt = System.currentTimeMillis();
            moveOut(world, m); // someone may have walked in while it filled
            if (!settings.getBoolean("mines.announce")) return;
            Location middle = new Location(world, (m.x1() + m.x2()) / 2.0, (m.y1() + m.y2()) / 2.0, (m.z1() + m.z2()) / 2.0);
            double reach = Math.max(m.x2() - m.x1(), m.z2() - m.z1()) / 2.0 + 48;
            for (Player p : world.getPlayers()) if (p.getLocation().distanceSquared(middle) <= reach * reach) Msg.info(p, "Mine " + m.name() + " was refilled.");
        });
    }

    private static void moveOut(World world, MineStore.Mine m) {
        SavedLocation spawn = Places.read(m.spawn());
        Location to = spawn == null ? null : spawn.toLocation();
        if (to == null) to = world.getSpawnLocation();
        for (Player p : world.getPlayers()) {
            Location at = p.getLocation();
            if (m.contains(m.world(), at.getBlockX(), at.getBlockY(), at.getBlockZ()) || m.contains(m.world(), at.getBlockX(), at.getBlockY() + 1, at.getBlockZ())) p.teleport(to);
        }
    }

    // ---- commands

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "rankup" -> rankup(sender, args);
            case "prestige" -> prestige(sender);
            default -> mine(sender, args);
        }
        return true;
    }

    private void mine(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            if (mines.isEmpty()) Msg.info(sender, "There are no mines yet." + (sender.hasPermission(ADMIN) ? " Stand at two corners and use /mine pos1, /mine pos2 and /mine create <name>." : ""));
            else {
                Msg.raw(sender, "§6Mines §7- /mine <name> takes you there");
                for (State s : mines.values()) {
                    boolean open = !(sender instanceof Player p) || open(p, s.mine);
                    Msg.raw(sender, (open ? "§a" : "§8") + s.mine.name() + (s.mine.rank().isEmpty() ? "" : " §7(rank " + s.mine.rank() + ")") + (open ? "" : " §7- locked"));
                }
            }
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (STAFF.contains(sub)) {
            if (sender.hasPermission(ADMIN)) admin(sender, sub, args);
            else Msg.err(sender, "You don't have permission.");
            return;
        }
        State s = mines.get(sub);
        if (s == null) Msg.err(sender, "No mine is called " + args[0] + ". See /mine list.");
        else if (!(sender instanceof Player player)) Msg.err(sender, "Only players can go to a mine.");
        else if (!open(player, s.mine)) Msg.err(player, "This mine opens at rank " + s.mine.rank() + ". See /rankup.");
        else {
            SavedLocation spawn = Places.read(s.mine.spawn());
            Location at = spawn == null ? null : spawn.toLocation();
            if (at == null) Msg.err(player, "That mine's world is not loaded.");
            else teleports.teleport(player, at, "warp", "mine " + s.mine.name(), true, null);
        }
    }

    private void admin(CommandSender sender, String sub, String[] args) {
        if (sub.equals("pos1") || sub.equals("pos2")) {
            if (!(sender instanceof Player p)) {
                Msg.err(sender, "Stand at the corner in game.");
                return;
            }
            corners.computeIfAbsent(p.getUniqueId(), k -> new Location[2])[sub.equals("pos1") ? 0 : 1] = p.getLocation().getBlock().getLocation();
            Location at = p.getLocation();
            Msg.ok(sender, "Corner " + sub.substring(3) + ": " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ() + " (the block your feet are in).");
            return;
        }
        if (sub.equals("selection")) {
            Outside.Selection s = sender instanceof Player p ? outside.selection(p) : null;
            if (!(sender instanceof Player p)) Msg.err(sender, "Select the mine in game.");
            else if (!outside.hasSelections()) Msg.err(sender, "That needs WorldEdit and the worldedit module: /settings set worldedit.enabled on.");
            else if (s == null) Msg.err(sender, "Select two corners in this world with WorldEdit first.");
            else {
                corners.put(p.getUniqueId(), new Location[] {s.low(), s.high()});
                Msg.ok(sender, "Both corners set from your selection. Next: /mine create <name>.");
            }
            return;
        }
        if (sub.equals("setrank")) {
            setRank(sender, args);
            return;
        }
        if (sub.equals("help") || args.length < 2) {
            Msg.info(sender, "/mine pos1 | pos2 | selection | create <name> | fill <name> <BLOCK weight, ...> | rank <name> <rank|none> | timer <name> <minutes> | setspawn <name> | refill <name> | info <name> | delete <name> | setrank <player> <rank> [prestige]");
            return;
        }
        String name = args[1].toLowerCase(Locale.ROOT);
        if (sub.equals("create")) {
            create(sender, name);
            return;
        }
        State s = mines.get(name);
        if (s == null) {
            Msg.err(sender, "No mine is called " + args[1] + ".");
            return;
        }
        MineStore.Mine m = s.mine;
        switch (sub) {
            case "fill" -> {
                String raw = Lookup.rest(args, 2);
                if (MineRules.fill(raw, MinesModule::isBlock) == null) Msg.err(sender, "Write it like: /mine fill " + name + " STONE 80, COAL_ORE 15, IRON_ORE 5");
                else update(sender, m.with(MineRules.fillText(MineRules.fill(raw, MinesModule::isBlock)), m.rank(), m.minutes(), m.spawn()), "Saved. /mine refill " + name + " shows it now.");
            }
            case "rank" -> {
                String rank = args.length == 3 ? args[2] : "";
                int tier = MineRules.tier(ladder, rank);
                if (rank.equalsIgnoreCase("none")) update(sender, m.with(m.fill(), "", m.minutes(), m.spawn()), "Mine " + name + " is open to everyone.");
                else if (tier < 0) Msg.err(sender, "Choose a rank from gameplay.mines.ladder, or none.");
                else update(sender, m.with(m.fill(), ladder.get(tier).name(), m.minutes(), m.spawn()), "Mine " + name + " opens at rank " + ladder.get(tier).name() + ".");
            }
            case "timer" -> {
                int minutes = -1;
                try {
                    minutes = args.length == 3 ? Integer.parseInt(args[2]) : -1;
                } catch (NumberFormatException ignored) {
                    // answered below
                }
                if (minutes < 0 || minutes > 10080) Msg.err(sender, "Give minutes from 1 to 10080, or 0 for no timer.");
                else update(sender, m.with(m.fill(), m.rank(), minutes, m.spawn()), minutes == 0 ? "No timer for " + name + "." : "Mine " + name + " refills every " + minutes + " minutes.");
            }
            case "setspawn" -> {
                if (!(sender instanceof Player p)) Msg.err(sender, "Stand at the place in game.");
                else if (inside(m, p.getLocation())) Msg.err(sender, "Stand outside the mine, so refills don't bury anyone.");
                else update(sender, m.with(m.fill(), m.rank(), m.minutes(), Places.write(SavedLocation.of(p.getLocation()))), "Players arrive here now.");
            }
            case "refill" -> {
                refill(s);
                Msg.ok(sender, "Refilling " + name + ".");
            }
            case "info" -> Msg.info(sender, name + ": " + m.world() + " " + m.x1() + "," + m.y1() + "," + m.z1() + " to " + m.x2() + "," + m.y2() + "," + m.z2() + ", "
                    + m.volume() + " blocks, " + s.broken + " mined. Filling: " + m.fill() + ". Rank: " + (m.rank().isEmpty() ? "none" : m.rank()) + ". Timer: " + m.minutes() + " min.");
            case "delete" -> {
                if (!confirm.check(sender.getName(), "delete " + name)) {
                    Msg.info(sender, "This forgets the mine " + name + "; its blocks stay. Type it again within 30 seconds to confirm.");
                    return;
                }
                mines.remove(name);
                db.async(() -> store.delete(name));
                audit.record(sender.getName(), "mine-delete", name, m.world());
                Msg.ok(sender, "Mine " + name + " is gone.");
            }
            default -> { }
        }
    }

    private static boolean inside(MineStore.Mine m, Location at) {
        return m.contains(at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
    }

    private void create(CommandSender sender, String name) {
        Location[] c = sender instanceof Player p ? corners.get(p.getUniqueId()) : null;
        if (c == null || c[0] == null || c[1] == null || c[0].getWorld() != c[1].getWorld()) {
            Msg.err(sender, "Mark two corners in one world first: /mine pos1 and /mine pos2.");
            return;
        }
        if (!Names.isValid(name) || mines.containsKey(name) || name.equals("list") || STAFF.contains(name)) {
            Msg.err(sender, "Use a new name of letters, numbers, _ or -.");
            return;
        }
        SavedLocation here = SavedLocation.of(((Player) sender).getLocation());
        MineStore.Mine m = new MineStore.Mine(name, c[0].getWorld().getName(), Math.min(c[0].getBlockX(), c[1].getBlockX()), Math.min(c[0].getBlockY(), c[1].getBlockY()),
                Math.min(c[0].getBlockZ(), c[1].getBlockZ()), Math.max(c[0].getBlockX(), c[1].getBlockX()), Math.max(c[0].getBlockY(), c[1].getBlockY()),
                Math.max(c[0].getBlockZ(), c[1].getBlockZ()), "STONE 80, COAL_ORE 15, IRON_ORE 5", "", 15, Places.write(here));
        long max = settings.getInt("mines.max-blocks");
        if (m.volume() > max) {
            Msg.err(sender, "That is " + m.volume() + " blocks; the largest mine is " + max + " (mines.max-blocks).");
            return;
        }
        for (State other : mines.values()) {
            MineStore.Mine o = other.mine;
            if (o.world().equals(m.world()) && o.x1() <= m.x2() && m.x1() <= o.x2() && o.y1() <= m.y2() && m.y1() <= o.y2() && o.z1() <= m.z2() && m.z1() <= o.z2()) {
                Msg.err(sender, "That overlaps the mine " + o.name() + ".");
                return;
            }
        }
        if (inside(m, ((Player) sender).getLocation())) {
            Msg.err(sender, "Step outside the mine first: players arrive where you stand now.");
            return;
        }
        if (!confirm.check(sender.getName(), "create " + name + m.world() + m.x1() + "," + m.y1() + "," + m.z1() + "," + m.volume())) {
            Msg.info(sender, "Every block between the corners (" + m.volume() + ") will be replaced when the mine fills. Players arrive where you stand. Type it again within 30 seconds to confirm.");
            return;
        }
        audit.record(sender.getName(), "mine-create", name, m.world() + " " + m.volume() + " blocks");
        update(sender, m, "Mine " + name + " is made. Set its blocks with /mine fill " + name + " <BLOCK weight, ...>.");
        refill(mines.get(name));
    }

    private void update(CommandSender sender, MineStore.Mine m, String done) {
        put(m);
        Tasks.db(plugin, db, () -> {
            store.save(m);
            return true;
        }, ok -> {
            if (ok == null) Msg.err(sender, "It works now, but could not be saved (see the server log). It will be lost on a restart.");
            else Msg.ok(sender, done);
        });
    }

    private void setRank(CommandSender sender, String[] args) {
        int tier = args.length >= 3 ? MineRules.tier(ladder, args[2]) : -1;
        int prestige = 0;
        try {
            prestige = args.length == 4 ? Integer.parseInt(args[3]) : 0;
        } catch (NumberFormatException e) {
            tier = -1;
        }
        if (tier < 0 || prestige < 0 || prestige > 1000) {
            Msg.info(sender, "Usage: /mine setrank <player> <rank> [prestige]");
            return;
        }
        MineStore.Standing to = new MineStore.Standing(tier, prestige);
        Lookup.player(plugin, db, directory, sender, args[1], who -> Tasks.db(plugin, db, () -> {
            store.set(who.uuid(), who.name(), to, now());
            return true;
        }, ok -> {
            if (ok == null) {
                Msg.err(sender, "Could not save that (database error).");
                return;
            }
            if (Bukkit.getPlayer(who.uuid()) != null) standings.put(who.uuid(), to);
            audit.record(sender.getName(), "mine-rank", who.name(), ladder.get(to.tier()).name() + ", prestige " + to.prestige());
            Msg.ok(sender, who.name() + " is now rank " + ladder.get(to.tier()).name() + ".");
        }));
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    private void rankup(CommandSender sender, String[] args) {
        if (ladder.isEmpty()) {
            Msg.err(sender, "This server has no mine ranks (gameplay.mines.ladder is empty).");
            return;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("top")) {
            Tasks.db(plugin, db, () -> store.top(10), rows -> {
                if (rows == null) Msg.err(sender, "Could not load the list (database error).");
                else if (rows.isEmpty()) Msg.info(sender, "Nobody has ranked up yet.");
                else {
                    int n = 0;
                    for (MineStore.Top t : rows) Msg.raw(sender, "§7" + ++n + ". §f" + t.name() + " §7- rank §a" + name(t.standing()) + (t.standing().prestige() > 0 ? " §7prestige §6" + t.standing().prestige() : ""));
                }
            });
            return;
        }
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can rank up.");
            return;
        }
        MineStore.Standing s = standing(player);
        if (s == null) return;
        int prestige = s.prestige();
        if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
            for (int i = 0; i < ladder.size(); i++) {
                long cents = price(i, prestige);
                Msg.raw(sender, (i == s.tier() ? "§a> " : i < s.tier() ? "§8" : "§f") + ladder.get(i).name() + " §7" + (i == 0 ? "start" : Money.format(cents, config.currencySymbol())));
            }
            return;
        }
        if (s.tier() >= ladder.size() - 1) {
            Msg.info(player, "You have the last rank, " + name(s) + "." + (settings.getBoolean("mines.prestige") ? " /prestige starts the ladder again." : ""));
            return;
        }
        long cents = price(s.tier() + 1, prestige);
        if (cents > 0 && !settings.isModuleEnabled("economy")) {
            Msg.err(player, "Ranks cost money, and the economy is off on this server.");
            return;
        }
        MineStore.Standing to = new MineStore.Standing(s.tier() + 1, prestige);
        String next = ladder.get(to.tier()).name();
        advance(player, s, to, cents, "Rank " + next, () -> Msg.ok(player, "You are now rank " + next + "."), "You need " + Money.format(cents, config.currencySymbol()) + " for rank " + next + ".");
    }

    private void prestige(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can prestige.");
            return;
        }
        if (!settings.getBoolean("mines.prestige")) {
            Msg.err(player, "Prestige is turned off on this server.");
            return;
        }
        MineStore.Standing s = standing(player);
        if (s == null) return;
        if (ladder.isEmpty() || s.tier() < ladder.size() - 1) {
            Msg.err(player, "Reach the last mine rank first. See /rankup list.");
            return;
        }
        if (s.prestige() >= settings.getInt("mines.prestige-max")) {
            Msg.err(player, "You have the highest prestige.");
            return;
        }
        if (!confirm.check(player.getUniqueId(), "prestige " + s.prestige())) {
            Msg.info(player, "You go back to rank " + ladder.get(0).name() + " and rank-ups cost " + settings.getInt("mines.prestige-cost-percent")
                    + "% more. Your money and items stay. Type it again within 30 seconds to confirm.");
            return;
        }
        MineStore.Standing to = new MineStore.Standing(0, s.prestige() + 1);
        advance(player, s, to, 0, "", () -> Bukkit.broadcastMessage("§6" + player.getName() + " reached prestige " + to.prestige() + "!"), "");
    }

    private void advance(Player player, MineStore.Standing from, MineStore.Standing to, long cents, String note, Runnable done, String poor) {
        UUID uuid = player.getUniqueId();
        if (!busy.add(uuid)) return;
        Tasks.db(plugin, db, () -> store.advance(uuid, player.getName(), from, to, cents, note, now()), r -> {
            busy.remove(uuid);
            if (r == null) Msg.err(player, "Could not do that (database error). Nothing was taken.");
            else if (r == MineStore.Status.NO_MONEY) Msg.err(player, poor);
            else if (r == MineStore.Status.CHANGED) {
                Msg.err(player, "Your rank changed meanwhile. Try again.");
                load(player);
            } else {
                if (player.isOnline()) standings.put(uuid, to);
                done.run();
            }
        });
    }

    /** The player's standing, kept inside a ladder that may have become shorter; null while it is loading. */
    private MineStore.Standing standing(Player player) {
        MineStore.Standing s = standings.get(player.getUniqueId());
        if (s == null) Msg.err(player, "Your rank is still loading; try again in a moment.");
        return s;
    }

    private String name(MineStore.Standing s) {
        return ladder.isEmpty() ? "?" : ladder.get(Math.min(s.tier(), ladder.size() - 1)).name();
    }

    private long price(int tier, int prestige) {
        return MineRules.price(ladder.get(tier).cents(), prestige, settings.getInt("mines.prestige-cost-percent"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        boolean admin = sender.hasPermission(ADMIN);
        if (command.getName().equalsIgnoreCase("rankup")) {
            if (args.length == 1) out.addAll(List.of("list", "top"));
        } else if (command.getName().equalsIgnoreCase("mine")) {
            if (args.length == 1) {
                out.add("list");
                out.addAll(mines.keySet());
                if (admin) out.addAll(List.of("pos1", "pos2", "selection", "create", "fill", "rank", "timer", "setspawn", "refill", "info", "delete", "setrank"));
            } else if (admin && args.length == 2) out.addAll(args[0].equalsIgnoreCase("setrank") ? Lookup.onlineNames() : new ArrayList<>(mines.keySet()));
            else if (admin && args.length == 3 && (args[0].equalsIgnoreCase("rank") || args[0].equalsIgnoreCase("setrank"))) for (MineRules.Rank r : ladder) out.add(r.name());
        }
        return Lookup.matching(out, args);
    }
}
