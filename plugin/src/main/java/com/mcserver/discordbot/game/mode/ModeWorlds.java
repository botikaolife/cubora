package com.mcserver.discordbot.game.mode;

import com.mcserver.discordbot.db.Database;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.List;
import java.util.Random;

/**
 * The worlds the plot and island modules own. A world is only made when staff ask for it with
 * {@code admin createworld}; after that it is loaded whenever its module starts. Its layout (plot size, road) is stored
 * with it, so changing the setting later cannot shift existing plots. Worlds are never deleted. Main thread only.
 */
public final class ModeWorlds {

    public enum Kind {
        PLOTS, ISLANDS;

        String world() {
            return this == PLOTS ? plots : islands;
        }
    }

    /** @param style how the roads between plots look: 0 plain, as in worlds from before, 1 paved paths, 2 narrow paths between low walls */
    public record Layout(String world, int size, int gap, int style) { }

    // Not constants: a server from before Cubora's new name has these worlds under other names, see keepNames.
    private static volatile String plots;
    private static volatile String islands;
    private static volatile String hub;

    static {
        forgetNames();
    }

    /** Y of the ground in the plot world. */
    public static final int GROUND = 64;
    private static final int BEDROCK = 40;
    private static final int STYLE = 2;
    /** Blocks above the ground that a road can have. */
    private static final int ROAD_HIGH = 4;

    private final Plugin plugin;
    private final Database db;

    public ModeWorlds(Plugin plugin, Database db) {
        this.plugin = plugin;
        this.db = db;
    }

    /** The world of the hub module. It is empty; what stands there comes from {@code HubPlan}. */
    public static String hub() {
        return hub;
    }

    public static String plots() {
        return plots;
    }

    public static String islands() {
        return islands;
    }

    /** Worlds that were made earlier keep their name. Call it once the database is open, before any module starts. */
    public static void keepNames(Database db) {
        forgetNames();
        String made = "SELECT world FROM mc_mode_worlds WHERE kind = ?";
        plots = orElse(db.queryOne(made, r -> r.getString(1), Kind.PLOTS.name()), plots);
        islands = orElse(db.queryOne(made, r -> r.getString(1), Kind.ISLANDS.name()), islands);
        hub = orElse(db.queryOne("SELECT value FROM mc_hub WHERE key = 'world'", r -> r.getString(1)), hub);
    }

    /** Back to what a new server gets. */
    public static void forgetNames() {
        plots = "cubora_plots";
        islands = "cubora_islands";
        hub = "cubora_hub";
    }

    private static String orElse(String made, String otherwise) {
        return made == null || made.isBlank() ? otherwise : made;
    }

    /** True for a world made by one of the modes, whether or not it is switched on. */
    public static boolean reserved(String world) {
        if (hub.equalsIgnoreCase(world)) return true;
        for (Kind k : Kind.values()) if (k.world().equalsIgnoreCase(world)) return true;
        return false;
    }

    /** The layout of a world that was created earlier, or null. A single small read. */
    public Layout layout(Kind kind) {
        return db.queryOne("SELECT world, size, gap, style FROM mc_mode_worlds WHERE kind = ?",
                r -> new Layout(r.getString(1), r.getInt(2), r.getInt(3), r.getInt(4)), kind.name());
    }

    /** Loads the world of a layout; null when Bukkit refuses. */
    public World load(Kind kind, Layout layout) {
        World loaded = Bukkit.getWorld(layout.world());
        if (loaded != null) return loaded;
        ChunkGenerator generator = kind == Kind.PLOTS ? new PlotGenerator(layout.size(), layout.gap(), layout.style()) : new VoidGenerator();
        boolean fresh = !folderExists(layout.world());
        World world = new WorldCreator(layout.world()).generator(generator).generateStructures(false).createWorld();
        if (world == null) {
            plugin.getLogger().warning("The world " + layout.world() + " could not be loaded.");
            return null;
        }
        if (fresh && Boolean.TRUE.equals(Bukkit.getWorlds().get(0).getGameRuleValue(GameRule.KEEP_INVENTORY))) world.setGameRule(GameRule.KEEP_INVENTORY, true);
        if (kind == Kind.PLOTS) {
            world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
            world.setGameRule(GameRule.DO_FIRE_TICK, false);
            world.setGameRule(GameRule.MOB_GRIEFING, false);
        }
        return world;
    }

    /**
     * Makes the world of a kind for the first time.
     *
     * @return null when it worked, or the reason it did not
     */
    public String create(Kind kind, int size, int gap, long now) {
        if (layout(kind) != null) return "That world already exists.";
        if (folderExists(kind.world())) {
            return "There is already a folder called " + kind.world() + " on the server that Cubora did not make. Move it away first.";
        }
        Layout layout = new Layout(kind.world(), size, gap, STYLE);
        if (load(kind, layout) == null) return "The world could not be created (see the server log).";
        db.update("INSERT INTO mc_mode_worlds(kind, world, size, gap, style, created_at) VALUES (?,?,?,?,?,?)", kind.name(), layout.world(), size, gap, layout.style(), now);
        return null;
    }

    /** What the plot world is called when it is made anew. */
    public static String nextPlots() {
        int n = 2;
        while (folderExists("cubora_plots_" + n)) n++;
        return "cubora_plots_" + n;
    }

    /** Makes another plot world, for example with plots of another size. The old one stays on the disk. Null when it worked. */
    public String remakePlots(int size, int gap, long now) {
        Layout layout = new Layout(nextPlots(), size, gap, STYLE);
        if (load(Kind.PLOTS, layout) == null) return "The world could not be created (see the server log).";
        db.update("UPDATE mc_mode_worlds SET world = ?, size = ?, gap = ?, style = ?, created_at = ? WHERE kind = ?", layout.world(), size, gap, layout.style(), now, Kind.PLOTS.name());
        plots = layout.world();
        return null;
    }

    /** Loads or makes the hub's world; null when Bukkit refuses. */
    public static World hubWorld() {
        World loaded = Bukkit.getWorld(hub);
        return loaded != null ? loaded : new WorldCreator(hub).generator(new VoidGenerator()).generateStructures(false).createWorld();
    }

    /** Paper 26.1 moved worlds from the server folder into the main world's {@code dimensions/minecraft} folder. */
    /** A world with nothing in it, for One Block. */
    public static World empty(String name) {
        return new org.bukkit.WorldCreator(name).generator(new VoidGenerator()).generateStructures(false).createWorld();
    }

    public static boolean folderExists(String world) {
        return folder(world) != null;
    }

    /** The folder of a world that exists on the disk, or null. */
    public static File folder(String world) {
        File container = Bukkit.getWorldContainer();
        File old = new File(container, world);
        if (old.exists()) return old;
        File now = new File(container, Bukkit.getWorlds().get(0).getName() + "/dimensions/minecraft/" + world);
        return now.exists() ? now : null;
    }

    /** The block the plot world has at a place before anyone builds there. */
    public static Material original(int x, int y, int z, int size, int road) {
        return original(x, y, z, size, road, 0);
    }

    public static Material original(int x, int y, int z, int size, int road, int style) {
        if (y < BEDROCK || y > GROUND + ROAD_HIGH) return Material.AIR;
        if (y == BEDROCK) return Material.BEDROCK;
        if (style == 2 && y >= GROUND - 1 && Grid.plotAt(x, z, size, road) == null) return lane(x, y - GROUND, z, size, road);
        if (y > GROUND) return Material.AIR;
        if (Grid.plotAt(x, z, size, road) == null) return style == 0 || y < GROUND ? Material.SMOOTH_STONE : path(x, z, size, road);
        return y == GROUND ? Material.GRASS_BLOCK : Material.DIRT;
    }

    /** The top of a road: a kerb along the plots, a pale line with lamps down the middle, and squares at the crossings. */
    private static Material path(int x, int z, int size, int road) {
        int pitch = size + road;
        int lx = Math.floorMod(x, pitch) - size;
        int lz = Math.floorMod(z, pitch) - size;
        int middle = (road - 1) / 2;
        if (lx >= 0 && lz >= 0) return lx == middle && lz == middle ? Material.SEA_LANTERN : Material.POLISHED_ANDESITE;
        int across = lx >= 0 ? lx : lz;
        int along = lx >= 0 ? z : x;
        if (across == 0 || across == road - 1) return Material.STONE_BRICKS;
        if (across == middle) return Math.floorMod(along, 8) == 4 ? Material.SEA_LANTERN : Material.SMOOTH_QUARTZ;
        return Material.SMOOTH_STONE;
    }

    /**
     * A road of the newest style: a pale path between low walls, a gate to every plot in the middle
     * of its side, and a lamp post at every corner.
     *
     * @param up measured from the ground, where people walk
     */
    private static Material lane(int x, int up, int z, int size, int road) {
        int pitch = size + road;
        int lx = Math.floorMod(x, pitch) - size;
        int lz = Math.floorMod(z, pitch) - size;
        boolean crossing = lx >= 0 && lz >= 0;
        int across = lx >= 0 ? lx : lz;
        int along = lx >= 0 ? lz + size : lx + size;
        int middle = road / 2;
        if (up < 0) return Material.STONE;
        if (crossing) {
            boolean corner = (lx == 0 || lx == road - 1) && (lz == 0 || lz == road - 1);
            if (corner) return up <= 1 ? Material.STONE_BRICKS : up <= 3 ? Material.STONE_BRICK_WALL : up == 4 ? Material.LANTERN : Material.AIR;
            if (up > 0) return Material.AIR;
            return lx == middle && lz == middle ? Material.CHISELED_STONE_BRICKS : Math.abs(lx - middle) + Math.abs(lz - middle) == 1 ? Material.POLISHED_ANDESITE : Material.SMOOTH_STONE;
        }
        if (across == 0 || across == road - 1) {
            boolean gate = Math.abs(along - size / 2) <= 2;
            boolean post = Math.abs(along - size / 2) == 3;
            if (up == 0) return gate ? Material.POLISHED_ANDESITE : Material.STONE_BRICKS;
            if (up == 1) return gate ? Material.AIR : post ? Material.STONE_BRICKS : Material.STONE_BRICK_SLAB;
            return up == 2 && post ? Material.LANTERN : Material.AIR;
        }
        if (up > 0) return Material.AIR;
        return across == middle && Math.floorMod(along, 4) == 2 ? Material.POLISHED_ANDESITE : Material.SMOOTH_STONE;
    }

    private static class VoidGenerator extends ChunkGenerator {
        @Override
        public BiomeProvider getDefaultBiomeProvider(WorldInfo info) {
            return new BiomeProvider() {
                @Override public Biome getBiome(WorldInfo i, int x, int y, int z) { return Biome.PLAINS; }
                @Override public List<Biome> getBiomes(WorldInfo i) { return List.of(Biome.PLAINS); }
            };
        }

        @Override
        public Location getFixedSpawnLocation(World world, Random random) {
            return new Location(world, 0.5, GROUND + 1, 0.5);
        }
    }

    private static final class PlotGenerator extends VoidGenerator {
        private final int size;
        private final int road;
        private final int style;

        PlotGenerator(int size, int road, int style) {
            this.size = size;
            this.road = road;
            this.style = style;
        }

        /** In the surface step: Paper 26.4 turns every block placed in the noise step into stone. */
        @Override
        public void generateSurface(WorldInfo info, Random random, int chunkX, int chunkZ, ChunkData data) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = BEDROCK; y <= GROUND + ROAD_HIGH; y++) data.setBlock(x, y, z, original(chunkX * 16 + x, y, chunkZ * 16 + z, size, road, style));
                }
            }
        }

        /** In the middle of the road beside plot 0,0. */
        @Override
        public Location getFixedSpawnLocation(World world, Random random) {
            return new Location(world, -road / 2.0, GROUND + 1, -road / 2.0);
        }
    }

}
