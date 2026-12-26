package com.mcserver.discordbot.game.oneblock;

import com.mcserver.discordbot.game.mode.Grid;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.teleport.SafeLocation;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The {@code oneblock} module: in a One Block world there is one block in the sky, and a new one comes whenever it is
 * broken. Everyone shares block 0 in the middle; with {@code oneblock.together} off each player gets one of their own,
 * far away from the others. Whose block is which and how often each was broken is kept in the world itself, so a new
 * map starts at zero. Main thread only.
 */
public final class OneBlockModule implements Listener {

    private static final int MOST_MOBS = 8;
    /** Blocks between two players' own blocks. */
    private static final int GAP = 256;
    private static final String CELL = "oneblock_cell_";

    private final Plugin plugin;
    private final SettingsService settings;
    private final WorldsModule worlds;
    private final NamespacedKey count;
    private final NamespacedKey cells;
    private BukkitTask watch;

    public OneBlockModule(Plugin plugin, SettingsService settings, WorldsModule worlds) {
        this.plugin = plugin;
        this.settings = settings;
        this.worlds = worlds;
        this.count = new NamespacedKey(plugin, "oneblock_broken");
        this.cells = new NamespacedKey(plugin, "oneblock_cells");
    }

    public void start() {
        watch = Bukkit.getScheduler().runTaskTimer(plugin, this::look, 10, 10);
    }

    public void stop() {
        if (watch != null) watch.cancel();
        watch = null;
    }

    /** Puts a block back should anything else have taken it, and brings back who fell. */
    private void look() {
        for (WorldsModule.Ground ground : worlds.oneBlock()) {
            World w = Bukkit.getWorld(ground.worlds().get(0));
            if (w == null || w.getPlayers().isEmpty()) continue;
            for (int i = 0; i <= owned(w); i++) {
                Block b = block(w, i);
                if (!w.isChunkLoaded(b.getX() >> 4, b.getZ() >> 4) || !b.getType().isAir()) continue;
                place(b, i);
                lift(b);
            }
            for (Player p : w.getPlayers()) if (p.getLocation().getY() < w.getMinHeight() && rescues(p)) rescue(p);
        }
    }

    // ---- which block is whose

    /** How many players have a block of their own here. They are numbered from 1; 0 is the one for all. */
    private int owned(World w) {
        return w.getPersistentDataContainer().getOrDefault(cells, PersistentDataType.INTEGER, 0);
    }

    private static Block block(World w, int index) {
        Grid.Cell cell = index == 0 ? new Grid.Cell(0, 0) : Grid.spiral(index);
        return w.getBlockAt(cell.x() * GAP, ModeWorlds.GROUND, cell.z() * GAP);
    }

    /** The number of the block this player plays on; they get one if they need it. */
    private int indexFor(World w, Player p) {
        if (p == null || settings.getBoolean("oneblock.together")) return 0;
        NamespacedKey mine = new NamespacedKey(plugin, CELL + p.getUniqueId());
        Integer known = w.getPersistentDataContainer().get(mine, PersistentDataType.INTEGER);
        if (known != null) return known;
        int next = owned(w) + 1;
        w.getPersistentDataContainer().set(cells, PersistentDataType.INTEGER, next);
        w.getPersistentDataContainer().set(mine, PersistentDataType.INTEGER, next);
        return next;
    }

    /** The number of a block that comes back, or -1 for any other. */
    private int index(Block b) {
        if (b.getY() != ModeWorlds.GROUND || Math.floorMod(b.getX(), GAP) != 0 || Math.floorMod(b.getZ(), GAP) != 0) return -1;
        String world = b.getWorld().getName();
        if (worlds.oneBlock().stream().noneMatch(g -> g.worlds().get(0).equals(world))) return -1;
        for (int i = 0; i <= owned(b.getWorld()); i++) if (block(b.getWorld(), i).equals(b)) return i;
        return -1;
    }

    private boolean is(Block b) {
        return index(b) >= 0;
    }

    /** Where a player stands on their block. The block is there before anybody arrives. */
    public Location spawn(World w, Player p) {
        int index = indexFor(w, p);
        Block b = block(w, index);
        if (b.getType().isAir()) place(b, index);
        Location at = b.getLocation().add(0.5, 1, 0.5);
        if (b.getRelative(0, 1, 0).isPassable() && b.getRelative(0, 2, 0).isPassable()) return at;
        // Somebody built on it.
        Location near = SafeLocation.adjust(at);
        return near != null ? near : w.getHighestBlockAt(at).getLocation().add(0.5, 1, 0.5);
    }

    // ---- the void

    private boolean rescues(Player p) {
        return settings.getBoolean("oneblock.void-rescue") && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR;
    }

    private void rescue(Player p) {
        p.leaveVehicle();
        p.setFallDistance(0);
        p.setVelocity(new Vector());
        p.teleport(spawn(p.getWorld(), p));
        p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize(Msg.tr(p, "§7You fell. Back on the block.")));
    }

    /** Below the lowest block nothing can catch a player any more, so there is no need to wait until the void hurts. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFall(org.bukkit.event.player.PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (e.getTo().getY() >= e.getTo().getWorld().getMinHeight() || p.getWorld() != e.getTo().getWorld() || !rescues(p)) return;
        String world = p.getWorld().getName();
        if (worlds.oneBlock().stream().anyMatch(g -> g.worlds().get(0).equals(world))) rescue(p);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVoid(EntityDamageEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.VOID || !(e.getEntity() instanceof Player p)) return;
        String world = p.getWorld().getName();
        if (worlds.oneBlock().stream().noneMatch(g -> g.worlds().get(0).equals(world)) || !rescues(p)) return;
        e.setCancelled(true);
        rescue(p);
    }

    // ---- the block

    private NamespacedKey count(int index) {
        return index == 0 ? count : new NamespacedKey(plugin, count.getKey() + "_" + index);
    }

    private int broken(World w, int index) {
        return w.getPersistentDataContainer().getOrDefault(count(index), PersistentDataType.INTEGER, 0);
    }

    private int length() {
        return (int) settings.getInt("oneblock.phase-percent");
    }

    private void place(Block b, int index) {
        World w = b.getWorld();
        int broken = Phases.scaled(broken(w, index), length());
        ThreadLocalRandom chance = ThreadLocalRandom.current();
        Material next = Phases.block(broken, chance);
        if (next == Material.CHEST && !settings.getBoolean("oneblock.chests")) next = Phases.at(broken).blocks().get(0);
        b.setType(next, false);
        if (next == Material.CHEST && b.getState() instanceof Chest chest) {
            List<Material> loot = Phases.at(broken).loot();
            for (int i = 0; i < 4; i++) {
                Material m = loot.get(chance.nextInt(loot.size()));
                int most = Math.min(4, m.getMaxStackSize());
                chest.getBlockInventory().setItem(chance.nextInt(27), new ItemStack(m, 1 + chance.nextInt(most)));
            }
        }
        EntityType mob = settings.getBoolean("oneblock.creatures") ? Phases.mob(broken, chance) : null;
        if (mob != null && near(b) < MOST_MOBS) w.spawnEntity(b.getLocation().add(0.5, 1, 0.5), mob);
    }

    /** Whoever dug from on top has begun to fall: back onto the new block, or they would slip past it into the void. */
    private static void lift(Block b) {
        for (Player p : b.getWorld().getPlayers()) {
            Location at = p.getLocation();
            if (Math.abs(at.getX() - b.getX() - 0.5) > 0.8 || Math.abs(at.getZ() - b.getZ() - 0.5) > 0.8 || at.getY() >= ModeWorlds.GROUND + 1 || at.getY() < ModeWorlds.GROUND - 8) continue;
            at.setY(ModeWorlds.GROUND + 1);
            p.setFallDistance(0);
            p.teleport(at);
        }
    }

    private static int near(Block b) {
        int n = 0;
        for (Entity e : b.getWorld().getNearbyEntities(b.getLocation(), 16, 16, 16)) if (e instanceof LivingEntity && !(e instanceof Player)) n++;
        return n;
    }

    /** Last of all, so that a block somebody protects stays and counts nothing. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        int index = index(b);
        if (index < 0) return;
        Player p = e.getPlayer();
        World w = b.getWorld();
        // Dropped a block higher, or the items would fall into the void.
        Location above = b.getLocation().add(0.5, 1.1, 0.5);
        if (b.getState() instanceof Container box) {
            for (ItemStack item : box.getInventory().getContents()) if (item != null && !item.getType().isAir()) drop(above, item);
            box.getInventory().clear();
        }
        if (e.isDropItems() && p.getGameMode() != GameMode.CREATIVE) for (ItemStack item : b.getDrops(p.getInventory().getItemInMainHand(), p)) drop(above, item);
        e.setDropItems(false);
        int now = broken(w, index) + 1;
        w.getPersistentDataContainer().set(count(index), PersistentDataType.INTEGER, now);
        int length = length();
        int scaled = Phases.scaled(now, length);
        Phases.Phase phase = Phases.at(scaled);
        Phases.Phase next = Phases.next(scaled);
        if (phase != Phases.at(Phases.scaled(now - 1, length))) {
            for (Player other : index == 0 ? w.getPlayers() : List.of(p)) Msg.info(other, "A new phase begins: §f" + phase.name() + "§7!");
        }
        p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize(Msg.tr(p, "§aBlock " + now + " §7· " + phase.name()
                + (next == null ? "" : " · " + next.name() + " in " + (Phases.breaks(next, length) - now)))));
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (watch == null || !b.getType().isAir()) return;
            place(b, index);
            lift(b);
        });
    }

    /** Straight up and down, so that it lands on the block again. */
    private static void drop(Location at, ItemStack item) {
        at.getWorld().dropItem(at, item).setVelocity(new Vector(0, 0.15, 0));
    }

    // ---- nothing else takes it away

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (is(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFade(BlockFadeEvent e) {
        if (is(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::is);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(this::is);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPush(BlockPistonExtendEvent e) {
        if (e.getBlocks().stream().anyMatch(this::is)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPull(BlockPistonRetractEvent e) {
        if (e.getBlocks().stream().anyMatch(this::is)) e.setCancelled(true);
    }

    /** An enderman must not carry it away. */
    @EventHandler(ignoreCancelled = true)
    public void onTake(EntityChangeBlockEvent e) {
        if (is(e.getBlock())) e.setCancelled(true);
    }
}
