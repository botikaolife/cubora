package com.mcserver.discordbot.game.mode;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/** Changes many blocks without freezing the server: one slice of work per tick. Main thread only. */
public final class BlockJobs {

    /** The material a block should become, or null to leave it alone. */
    public interface Wanted {
        Material at(int x, int y, int z);
    }

    private static final int BLOCKS_PER_TICK = 6000;

    private final Plugin plugin;
    private final Set<BukkitTask> tasks = new HashSet<>();

    public BlockJobs(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Stops work in progress (module off). What was already changed stays changed. */
    public void stop() {
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
    }

    /** Sets every block of a box, bottom to top. {@code done} runs when finished. */
    public void box(World world, int x1, int y1, int z1, int x2, int y2, int z2, Wanted wanted, Runnable done) {
        run(new Runnable() {
            private int x = x1;
            private int y = y1;
            private int z = z1;

            @Override
            public void run() {
                for (int i = 0; i < BLOCKS_PER_TICK && y <= y2; i++) {
                    Material m = wanted.at(x, y, z);
                    if (m != null) {
                        Block b = world.getBlockAt(x, y, z);
                        if (b.getType() != m) b.setType(m, false);
                    }
                    if (++x > x2) {
                        x = x1;
                        if (++z > z2) {
                            z = z1;
                            y++;
                        }
                    }
                }
                if (y > y2) throw new Finished();
            }
        }, done);
    }

    /** Puts whole columns back to {@code wanted} and removes everything in them except players, one chunk per tick. */
    public void columns(World world, int minX, int minZ, int maxX, int maxZ, Wanted wanted, Runnable done) {
        Deque<long[]> chunks = new ArrayDeque<>();
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) chunks.add(new long[] {cx, cz});
        run(() -> {
            long[] next = chunks.poll();
            if (next == null) throw new Finished();
            Chunk chunk = world.getChunkAt((int) next[0], (int) next[1]);
            int fromX = Math.max(minX, chunk.getX() << 4);
            int toX = Math.min(maxX, (chunk.getX() << 4) + 15);
            int fromZ = Math.max(minZ, chunk.getZ() << 4);
            int toZ = Math.min(maxZ, (chunk.getZ() << 4) + 15);
            for (int x = fromX; x <= toX; x++) {
                for (int z = fromZ; z <= toZ; z++) {
                    for (int y = world.getMinHeight(); y < world.getMaxHeight(); y++) {
                        Block b = world.getBlockAt(x, y, z);
                        Material m = wanted.at(x, y, z);
                        if (m != null && b.getType() != m) b.setType(m, false);
                    }
                }
            }
            for (Entity e : chunk.getEntities()) {
                int ex = e.getLocation().getBlockX();
                int ez = e.getLocation().getBlockZ();
                if (!(e instanceof Player) && ex >= minX && ex <= maxX && ez >= minZ && ez <= maxZ) e.remove();
            }
        }, done);
    }

    private void run(Runnable slice, Runnable done) {
        BukkitTask[] task = new BukkitTask[1];
        task[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            try {
                slice.run();
            } catch (Finished f) {
                task[0].cancel();
                tasks.remove(task[0]);
                done.run();
            } catch (RuntimeException e) {
                task[0].cancel();
                tasks.remove(task[0]);
                plugin.getLogger().warning("A block change stopped early: " + e);
                done.run();
            }
        }, 1L, 1L);
        tasks.add(task[0]);
    }

    private static final class Finished extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Finished() {
            super(null, null, false, false);
        }
    }
}
