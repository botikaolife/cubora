package com.mcserver.discordbot.game.blocklog;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The {@code blocklog} module: records who broke or placed which block (and, with {@code blocklog.containers}, who
 * opened a container) and lets staff with {@value #PERMISSION} look it up and undo griefing:
 * <ul>
 *   <li>{@code /blocklog inspect} - toggle the inspector: clicking a block shows its history instead of acting;</li>
 *   <li>{@code /blocklog lookup <player> [time]} - a player's recent changes;</li>
 *   <li>{@code /blocklog rollback <player> <time> [radius]} - a <b>preview</b> of what would be undone;</li>
 *   <li>{@code /blocklog confirm} - applies the previewed rollback (within {@value RollbackRules#CONFIRM_SECONDS}s).</li>
 * </ul>
 * A rollback never overwrites a block that changed again since (see {@link RollbackRules}) and is audited. Entries
 * are written in batches off the main thread and pruned after {@code blocklog.retention-days}. Switched off, nothing
 * is recorded and the history is kept.
 */
public final class BlockLogModule implements CommandExecutor, TabCompleter, Listener {

    public static final String PERMISSION = "minecord.blocklog";
    public static final String ROLLBACK = "minecord.blocklog.rollback";

    private record Pending(UUID player, String name, long seconds, int radius, Location center, List<BlockLogStore.Entry> entries,
                           int restore, int remove, int skip, long createdAt) { }

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final BlockLogStore store;
    private final PlayerDirectory directory;
    private final AuditLog audit;
    private final ConcurrentLinkedQueue<BlockLogStore.Entry> queue = new ConcurrentLinkedQueue<>();
    private final Set<UUID> inspectors = ConcurrentHashMap.newKeySet();
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private BukkitTask flushTask;
    private BukkitTask pruneTask;

    public BlockLogModule(Plugin plugin, Database db, SettingsService settings, BlockLogStore store, PlayerDirectory directory, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.directory = directory;
        this.audit = audit;
    }

    public void start() {
        flushTask = Bukkit.getScheduler().runTaskTimer(plugin, this::flush, 40L, 40L);
        pruneTask = Bukkit.getScheduler().runTaskTimer(plugin, this::prune, 100L, 20L * 60 * 60 * 6);
    }

    public void stop() {
        if (flushTask != null) flushTask.cancel();
        if (pruneTask != null) pruneTask.cancel();
        flushTask = null;
        pruneTask = null;
        flush();
        inspectors.clear();
        pending.clear();
    }

    private void flush() {
        List<BlockLogStore.Entry> batch = new ArrayList<>();
        BlockLogStore.Entry e;
        while ((e = queue.poll()) != null && batch.size() < 2_000) batch.add(e);
        if (!batch.isEmpty()) db.async(() -> store.addAll(batch));
    }

    private void prune() {
        long cutoff = Instant.now().getEpochSecond() - settings.getInt("blocklog.retention-days") * 86_400L;
        db.async(() -> {
            int n = store.prune(cutoff);
            if (n > 0) plugin.getLogger().info("Block log: removed " + n + " entries older than the retention.");
        });
    }

    private void log(Player p, Block b, String action, String data) {
        queue.add(new BlockLogStore.Entry(0, b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), p.getUniqueId(), p.getName(),
                action, data, Instant.now().getEpochSecond(), false));
    }

    // ---- recording -----------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        log(event.getPlayer(), event.getBlock(), "BREAK", event.getBlock().getBlockData().getAsString());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        log(event.getPlayer(), event.getBlockPlaced(), "PLACE", event.getBlockPlaced().getBlockData().getAsString());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInspect(PlayerInteractEvent event) {
        Player p = event.getPlayer();
        Block block = event.getClickedBlock();
        if (block == null) return;
        if (inspectors.contains(p.getUniqueId()) && p.hasPermission(PERMISSION)
                && (event.getAction() == Action.LEFT_CLICK_BLOCK || event.getAction() == Action.RIGHT_CLICK_BLOCK)) {
            event.setCancelled(true);
            Block target = event.getAction() == Action.RIGHT_CLICK_BLOCK && !(block.getState() instanceof Container)
                    ? block.getRelative(event.getBlockFace()) : block;
            show(p, target);
            return;
        }
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && settings.getBoolean("blocklog.containers")
                && block.getState() instanceof Container) {
            log(p, block, "CONTAINER", block.getBlockData().getAsString());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        inspectors.remove(event.getPlayer().getUniqueId());
        pending.remove(event.getPlayer().getName());
    }

    private void show(Player p, Block b) {
        String world = b.getWorld().getName();
        int x = b.getX(), y = b.getY(), z = b.getZ();
        flush();
        Tasks.db(plugin, db, () -> store.at(world, x, y, z, 8), rows -> {
            if (rows == null) {
                Msg.err(p, "Could not read the block history.");
                return;
            }
            Msg.info(p, "History of " + x + " " + y + " " + z + (rows.isEmpty() ? ": nothing recorded." : ":"));
            long now = Instant.now().getEpochSecond();
            for (BlockLogStore.Entry e : rows) Msg.raw(p, line(e, now));
        });
    }

    private static String line(BlockLogStore.Entry e, long now) {
        String verb = switch (e.action()) {
            case "BREAK" -> "\u00a7cbroke";
            case "PLACE" -> "\u00a7aplaced";
            default -> "\u00a7bopened";
        };
        return "\u00a78- \u00a77" + Durations.format(now - e.createdAt()) + " ago \u00a7f" + e.playerName() + " " + verb + " \u00a7f"
                + RollbackRules.material(e.blockData()) + (e.rolledBack() ? " \u00a78(rolled back)" : "");
    }

    // ---- commands ------------------------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "inspect", "i" -> {
                if (!(sender instanceof Player p)) {
                    Msg.err(sender, "Only players can inspect.");
                    return true;
                }
                boolean on = inspectors.add(p.getUniqueId());
                if (!on) inspectors.remove(p.getUniqueId());
                Msg.ok(sender, on ? "Inspector on: click a block to see its history." : "Inspector off.");
            }
            case "lookup" -> lookup(sender, args);
            case "rollback" -> rollback(sender, args);
            case "confirm" -> confirm(sender);
            default -> Msg.info(sender, "Usage: /blocklog inspect | lookup <player> [time] | rollback <player> <time> [radius] | confirm");
        }
        return true;
    }

    private void lookup(CommandSender sender, String[] args) {
        if (args.length < 2) {
            Msg.info(sender, "Usage: /blocklog lookup <player> [time]  (time: 30m, 6h, 3d; default 24h)");
            return;
        }
        OptionalLong time = args.length > 2 ? Durations.parseSeconds(args[2]) : OptionalLong.of(86_400);
        if (time.isEmpty()) {
            Msg.err(sender, "Unknown time: " + args[2] + ". Use 30m, 6h or 3d.");
            return;
        }
        long since = Instant.now().getEpochSecond() - time.getAsLong();
        flush();
        Tasks.db(plugin, db, () -> {
            PlayerDirectory.Known who = directory.find(args[1]);
            return who == null ? null : new Object[] {who, store.byPlayer(who.uuid(), since, 10)};
        }, result -> {
            if (result == null) {
                Msg.err(sender, "No player called " + args[1] + " has been here.");
                return;
            }
            PlayerDirectory.Known who = (PlayerDirectory.Known) result[0];
            @SuppressWarnings("unchecked") List<BlockLogStore.Entry> rows = (List<BlockLogStore.Entry>) result[1];
            long now = Instant.now().getEpochSecond();
            Msg.info(sender, who.name() + "'s latest changes" + (rows.isEmpty() ? ": none in that time." : ":"));
            for (BlockLogStore.Entry e : rows) {
                Msg.raw(sender, line(e, now) + " \u00a78at " + e.world() + " " + e.x() + " " + e.y() + " " + e.z());
            }
        });
    }

    private void rollback(CommandSender sender, String[] args) {
        if (!sender.hasPermission(ROLLBACK)) {
            Msg.err(sender, "You may look up history but not roll it back.");
            return;
        }
        if (args.length < 3) {
            Msg.info(sender, "Usage: /blocklog rollback <player> <time> [radius]  - shows a preview first");
            return;
        }
        OptionalLong time = Durations.parseSeconds(args[2]);
        if (time.isEmpty() || time.getAsLong() <= 0) {
            Msg.err(sender, "Unknown time: " + args[2] + ". Use 30m, 6h or 3d.");
            return;
        }
        int radius = -1;
        Location center = sender instanceof Player p ? p.getLocation() : null;
        if (args.length > 3) {
            try {
                radius = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                radius = -2;
            }
            if (radius < 1 || radius > RollbackRules.MAX_RADIUS || center == null) {
                Msg.err(sender, center == null ? "Only players can limit a rollback to a radius." : "Radius must be 1 to " + RollbackRules.MAX_RADIUS + ".");
                return;
            }
        }
        int finalRadius = radius;
        long seconds = time.getAsLong();
        long since = Instant.now().getEpochSecond() - seconds;
        flush();
        Tasks.db(plugin, db, () -> {
            PlayerDirectory.Known who = directory.find(args[1]);
            return who == null ? null : new Object[] {who, store.byPlayer(who.uuid(), since, RollbackRules.MAX_CHANGES)};
        }, result -> {
            if (result == null) {
                Msg.err(sender, "No player called " + args[1] + " has been here.");
                return;
            }
            PlayerDirectory.Known who = (PlayerDirectory.Known) result[0];
            @SuppressWarnings("unchecked") List<BlockLogStore.Entry> rows = (List<BlockLogStore.Entry>) result[1];
            List<BlockLogStore.Entry> chosen = new ArrayList<>();
            int restore = 0, remove = 0, skip = 0;
            for (BlockLogStore.Entry e : rows) {
                if (center != null && finalRadius > 0 && (!e.world().equals(center.getWorld().getName())
                        || !RollbackRules.within(e.x(), e.z(), center.getBlockX(), center.getBlockZ(), finalRadius))) continue;
                World w = Bukkit.getWorld(e.world());
                if (w == null) {
                    skip++;
                    continue;
                }
                Block b = w.getBlockAt(e.x(), e.y(), e.z());
                RollbackRules.Step step = RollbackRules.step(e.action(), RollbackRules.material(e.blockData()),
                        b.getType().getKey().getKey(), b.getType().isAir());
                switch (step) {
                    case RESTORE -> restore++;
                    case REMOVE -> remove++;
                    default -> skip++;
                }
                chosen.add(e);
            }
            if (restore + remove == 0) {
                Msg.info(sender, "Nothing to roll back for " + who.name() + " in that time" + (finalRadius > 0 ? " and radius." : ".")
                        + (skip > 0 ? " (" + skip + " changed again since and are left alone.)" : ""));
                return;
            }
            pending.put(sender.getName(), new Pending(who.uuid(), who.name(), seconds, finalRadius, center, chosen, restore, remove, skip,
                    Instant.now().getEpochSecond()));
            Msg.info(sender, "Preview: rolling back " + who.name() + "'s last " + Durations.format(seconds)
                    + (finalRadius > 0 ? " within " + finalRadius + " blocks" : "") + " would restore " + restore + " broken block(s) and remove "
                    + remove + " placed block(s). " + skip + " changed again since and would be left alone.");
            Msg.info(sender, "Type /blocklog confirm within " + RollbackRules.CONFIRM_SECONDS + " seconds to do it. Nothing has changed yet.");
        });
    }

    private void confirm(CommandSender sender) {
        Pending p = pending.remove(sender.getName());
        long now = Instant.now().getEpochSecond();
        if (p == null || now - p.createdAt() > RollbackRules.CONFIRM_SECONDS) {
            Msg.err(sender, "There is no rollback waiting for you. Run /blocklog rollback first.");
            return;
        }
        if (!sender.hasPermission(ROLLBACK)) {
            Msg.err(sender, "You don't have permission.");
            return;
        }
        int restored = 0, removed = 0, skipped = 0;
        List<Long> done = new ArrayList<>();
        for (BlockLogStore.Entry e : p.entries()) {
            World w = Bukkit.getWorld(e.world());
            if (w == null) {
                skipped++;
                continue;
            }
            Block b = w.getBlockAt(e.x(), e.y(), e.z());
            RollbackRules.Step step = RollbackRules.step(e.action(), RollbackRules.material(e.blockData()), b.getType().getKey().getKey(), b.getType().isAir());
            try {
                if (step == RollbackRules.Step.RESTORE) {
                    b.setBlockData(Bukkit.createBlockData(e.blockData()), false);
                    restored++;
                    done.add(e.id());
                } else if (step == RollbackRules.Step.REMOVE) {
                    b.setType(org.bukkit.Material.AIR, false);
                    removed++;
                    done.add(e.id());
                } else {
                    skipped++;
                }
            } catch (IllegalArgumentException ex) {
                skipped++;
            }
        }
        db.async(() -> store.markRolledBack(done));
        audit.record(sender.getName(), "rollback", p.name(), Durations.format(p.seconds()) + (p.radius() > 0 ? ", radius " + p.radius() : "")
                + ": restored " + restored + ", removed " + removed + ", skipped " + skipped);
        Msg.ok(sender, "Rolled back " + p.name() + ": restored " + restored + ", removed " + removed + ", left " + skipped + " alone.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERMISSION)) return List.of();
        String typed = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> options = new ArrayList<>();
        if (args.length == 1) options.addAll(List.of("inspect", "lookup", "rollback", "confirm"));
        else if (args.length == 2 && (args[0].equalsIgnoreCase("lookup") || args[0].equalsIgnoreCase("rollback"))) {
            for (Player p : Bukkit.getOnlinePlayers()) options.add(p.getName());
        } else if (args.length == 3) options.addAll(List.of("30m", "1h", "6h", "1d", "3d"));
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
