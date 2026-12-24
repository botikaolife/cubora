package com.mcserver.discordbot.game.worlds;

import com.mcserver.discordbot.game.teleport.SafeLocation;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * Puts buildings from files into a world: a spawn or an own lobby. The files lie in {@code plugins/Cubora/builds}. The
 * file is read in the background and the blocks are placed a little every tick. Main thread, one building at a time.
 */
public final class Builds {

    /** How long one tick may work, in nanoseconds. */
    private static final long WORK_TIME = 20_000_000;
    /** Blocks that got another name in a later Minecraft; whichever this server knows is used. */
    private static final Map<String, String> RENAMED = Map.of("grass", "short_grass", "short_grass", "grass", "chain", "iron_chain", "iron_chain", "chain", "sign", "oak_sign", "wall_sign", "oak_wall_sign", "grass_path", "dirt_path");
    private static final int LOOK_AROUND = 10;

    /** @param problem null when it worked @param stand where players can stand in it */
    public record Result(String problem, Location stand, String about) { }

    private final Plugin plugin;
    private BukkitTask task;
    private World world;
    private boolean busy;

    public Builds(Plugin plugin) {
        this.plugin = plugin;
    }

    private Path folder() {
        return plugin.getDataFolder().toPath().resolve("builds");
    }

    /** The files that are there. */
    public List<String> files() {
        if (!Files.isDirectory(folder())) return List.of();
        try (Stream<Path> all = Files.list(folder())) {
            return all.map(p -> p.getFileName().toString()).filter(Builds::fits).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static boolean fits(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        return low.endsWith(".schem") || low.endsWith(".nbt") || low.endsWith(".schematic");
    }

    public boolean busy() {
        return busy;
    }

    /** Module off. What stands already stays. */
    public void stop() {
        if (task != null) task.cancel();
        if (world != null) world.removePluginChunkTickets(plugin);
        task = null;
        world = null;
        busy = false;
    }

    /**
     * Reads a file and puts its middle at a place, with its lowest layer on the height of {@code at}. Everything in its
     * box is replaced.
     */
    public void place(String name, Location at, java.util.function.Consumer<Result> done) {
        if (busy) {
            done.accept(new Result("Another building is on its way. Try again when it stands.", null, null));
            return;
        }
        if (!files().contains(name)) { // also keeps every path outside the folder away
            done.accept(new Result("There is no building called " + name + " in plugins/Cubora/builds.", null, null));
            return;
        }
        busy = true;
        Path file = folder().resolve(name);
        CompletableFuture.supplyAsync(() -> {
            try (var in = Files.newInputStream(file)) {
                return new Object[] {BuildFile.read(in), null};
            } catch (BuildFile.Unreadable e) {
                return new Object[] {null, e.getMessage()};
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                plugin.getLogger().warning("The building " + name + " could not be read: " + e);
                return new Object[] {null, "This file could not be read (see the server log)."};
            }
        }).thenAccept(read -> Tasks.sync(plugin, () -> {
            if (!busy) return;
            if (read[0] == null) finish(done, new Result((String) read[1], null, null));
            else chunks((BuildFile) read[0], at, done);
        }));
    }

    private void finish(java.util.function.Consumer<Result> done, Result result) {
        stop();
        done.accept(result);
    }

    private void chunks(BuildFile b, Location at, java.util.function.Consumer<Result> done) {
        world = at.getWorld();
        int x = at.getBlockX() - b.width / 2;
        int z = at.getBlockZ() - b.length / 2;
        int y = Math.max(world.getMinHeight(), Math.min(at.getBlockY(), world.getMaxHeight() - b.height));
        if (b.height > world.getMaxHeight() - world.getMinHeight()) {
            finish(done, new Result("This building is taller than the world.", null, null));
            return;
        }
        List<CompletableFuture<?>> loading = new ArrayList<>();
        for (int cx = x >> 4; cx <= x + b.width - 1 >> 4; cx++) {
            for (int cz = z >> 4; cz <= z + b.length - 1 >> 4; cz++) loading.add(world.getChunkAtAsync(cx, cz).thenAccept(c -> c.addPluginChunkTicket(plugin)));
        }
        CompletableFuture.allOf(loading.toArray(new CompletableFuture<?>[0])).whenComplete((ok, error) -> Tasks.sync(plugin, () -> {
            if (!busy) return;
            if (error != null) finish(done, new Result("The world could not be loaded there (see the server log).", null, null));
            else blocks(b, x, y, z, done);
        }));
    }

    private void blocks(BuildFile b, int x0, int y0, int z0, java.util.function.Consumer<Result> done) {
        List<String> unknown = new ArrayList<>();
        BlockData[] data = new BlockData[b.palette.size()];
        for (int i = 0; i < data.length; i++) data[i] = block(b.palette.get(i), unknown);
        World in = world;
        int rows = b.height * b.length;
        int[] row = {0};
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long until = System.nanoTime() + WORK_TIME;
            while (row[0] < rows && System.nanoTime() < until) {
                int y = row[0] / b.length;
                int z = row[0]++ % b.length;
                for (int x = 0; x < b.width; x++) {
                    int id = b.at(x, y, z);
                    if (id < 0) continue;
                    Block there = in.getBlockAt(x0 + x, y0 + y, z0 + z);
                    if (data[id].getMaterial().isAir() ? !there.getType().isAir() : !there.getBlockData().equals(data[id])) there.setBlockData(data[id], false);
                }
            }
            if (row[0] < rows) return;
            Location stand = stand(b, in, x0, y0, z0);
            if (!unknown.isEmpty()) plugin.getLogger().warning("Blocks this Minecraft version does not know were left out: " + String.join(", ", unknown));
            finish(done, new Result(stand == null ? "The building stands, but there is no safe place for players in it. Go there and use /setspawn." : null, stand,
                    b.width + " x " + b.height + " x " + b.length + (unknown.isEmpty() ? "" : ", " + unknown.size() + " unknown blocks left out")));
        }, 1, 1);
    }

    private static BlockData block(String name, List<String> unknown) {
        try {
            return Bukkit.createBlockData(name);
        } catch (IllegalArgumentException e) {
            String id = name.replaceFirst("^minecraft:", "");
            String word = id.replaceFirst("\\[.*", "");
            if (RENAMED.containsKey(word)) {
                try {
                    return Bukkit.createBlockData("minecraft:" + RENAMED.get(word) + id.substring(word.length()));
                } catch (IllegalArgumentException again) {
                    // neither name is known
                }
            }
            Material plain = Material.matchMaterial(word); // the block is there, but not with these details
            if (plain != null && plain.isBlock()) return plain.createBlockData();
            unknown.add(word);
            return Material.AIR.createBlockData();
        }
    }

    /** Where its maker stood when they saved it, or the lowest open place near the middle, so not on a roof when there is a choice. */
    private static Location stand(BuildFile b, World world, int x0, int y0, int z0) {
        if (b.stood != null) {
            Location safe = SafeLocation.adjust(new Location(world, x0 + b.stood[0] + 0.5, y0 + b.stood[1], z0 + b.stood[2] + 0.5, 180, 0));
            if (safe != null) return safe;
        }
        int cx = x0 + b.width / 2;
        int cz = z0 + b.length / 2;
        for (int radius = LOOK_AROUND; radius <= Math.max(b.width, b.length); radius *= 2) {
            Location best = null;
            int near = 0;
            for (int x = Math.max(x0, cx - radius); x <= Math.min(x0 + b.width - 1, cx + radius); x++) {
                for (int z = Math.max(z0, cz - radius); z <= Math.min(z0 + b.length - 1, cz + radius); z++) {
                    int y = world.getHighestBlockYAt(x, z) + 1;
                    int far = (x - cx) * (x - cx) + (z - cz) * (z - cz);
                    if (best != null && (y > best.getBlockY() || y == best.getBlockY() && far >= near)) continue;
                    Location at = new Location(world, x + 0.5, y, z + 0.5, 180, 0);
                    if (y <= y0 || !SafeLocation.isSafe(at)) continue;
                    best = at;
                    near = far;
                }
            }
            if (best != null) return best;
        }
        return null;
    }
}
