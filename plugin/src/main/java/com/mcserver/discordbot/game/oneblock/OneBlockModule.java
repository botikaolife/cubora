package com.mcserver.discordbot.game.oneblock;

import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The {@code oneblock} module: in a One Block world there is one block in the sky, and a new one comes whenever it is
 * broken. How often that happened is kept in the world itself, so a new map starts at zero. Main thread only.
 */
public final class OneBlockModule implements Listener {

    private static final int MOST_MOBS = 8;

    private final Plugin plugin;
    private final WorldsModule worlds;
    private final NamespacedKey count;
    private BukkitTask watch;

    public OneBlockModule(Plugin plugin, WorldsModule worlds) {
        this.plugin = plugin;
        this.worlds = worlds;
        this.count = new NamespacedKey(plugin, "oneblock_broken");
    }

    public void start() {
        // Also puts the block back should anything else have taken it.
        watch = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (WorldsModule.Ground ground : worlds.oneBlock()) {
                World w = Bukkit.getWorld(ground.worlds().get(0));
                if (w != null && !w.getPlayers().isEmpty() && block(w).getType().isAir()) place(w);
            }
        }, 20, 20);
    }

    public void stop() {
        if (watch != null) watch.cancel();
        watch = null;
    }

    private static Block block(World w) {
        return w.getBlockAt(0, ModeWorlds.GROUND, 0);
    }

    private boolean is(Block b) {
        if (b.getX() != 0 || b.getZ() != 0 || b.getY() != ModeWorlds.GROUND) return false;
        String world = b.getWorld().getName();
        return worlds.oneBlock().stream().anyMatch(g -> g.worlds().get(0).equals(world));
    }

    private int broken(World w) {
        return w.getPersistentDataContainer().getOrDefault(count, PersistentDataType.INTEGER, 0);
    }

    private void place(World w) {
        int broken = broken(w);
        Block b = block(w);
        ThreadLocalRandom chance = ThreadLocalRandom.current();
        Material next = Phases.block(broken, chance);
        b.setType(next, false);
        if (next == Material.CHEST && b.getState() instanceof Chest chest) {
            List<Material> loot = Phases.at(broken).loot();
            for (int i = 0; i < 4; i++) {
                Material m = loot.get(chance.nextInt(loot.size()));
                int most = Math.min(4, m.getMaxStackSize());
                chest.getBlockInventory().setItem(chance.nextInt(27), new ItemStack(m, 1 + chance.nextInt(most)));
            }
        }
        EntityType mob = Phases.mob(broken, chance);
        if (mob != null && near(w) < MOST_MOBS) w.spawnEntity(b.getLocation().add(0.5, 1, 0.5), mob);
    }

    /** Whoever dug from on top has begun to fall: back onto the new block, or they would slip past it into the void. */
    private static void lift(World w) {
        for (Player p : w.getPlayers()) {
            Location at = p.getLocation();
            if (Math.abs(at.getX() - 0.5) > 0.8 || Math.abs(at.getZ() - 0.5) > 0.8 || at.getY() >= ModeWorlds.GROUND + 1 || at.getY() < ModeWorlds.GROUND - 4) continue;
            at.setY(ModeWorlds.GROUND + 1);
            p.setFallDistance(0);
            p.teleport(at);
        }
    }

    private static int near(World w) {
        int n = 0;
        for (Entity e : w.getNearbyEntities(block(w).getLocation(), 16, 16, 16)) if (e instanceof LivingEntity && !(e instanceof Player)) n++;
        return n;
    }

    /** Last of all, so that a block somebody protects stays and counts nothing. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (!is(b)) return;
        Player p = e.getPlayer();
        World w = b.getWorld();
        // Dropped a block higher, or the items would fall into the void.
        if (e.isDropItems() && p.getGameMode() != GameMode.CREATIVE) {
            for (ItemStack drop : b.getDrops(p.getInventory().getItemInMainHand(), p)) w.dropItem(b.getLocation().add(0.5, 1.1, 0.5), drop);
        }
        e.setDropItems(false);
        int now = broken(w) + 1;
        w.getPersistentDataContainer().set(count, PersistentDataType.INTEGER, now);
        Phases.Phase next = Phases.next(now);
        if (Phases.at(now).from() == now) for (Player other : w.getPlayers()) Msg.info(other, "A new phase begins: §f" + Phases.at(now).name() + "§7!");
        p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize(Msg.tr(p, "§aBlock " + now + " §7· " + Phases.at(now).name()
                + (next == null ? "" : " · " + next.name() + " in " + (next.from() - now)))));
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (watch == null || !b.getType().isAir()) return;
            place(w);
            lift(w);
        });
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
