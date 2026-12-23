package com.mcserver.discordbot.game.hub;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A box of blocks to draw in, in the words of {@code /setblock}. Pure. Blocks are placed without updates later, so
 * {@link #join()} works out what the game would: which way fences, walls and panes connect and how stairs turn corners.
 */
final class HubCanvas {

    private static final String[] SIDES = {"north", "east", "south", "west"};
    private static final int[][] STEPS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
    /** Parts of names of blocks that don't fill their whole space. */
    private static final String[] THIN = {"stairs", "slab", "leaves", "fence", "_wall", "pane", "lantern", "water", "trapdoor", "door", "carpet", "potted", "ladder", "pressure_plate",
            "campfire", "bell", "lightning_rod", "candle", "button", "torch", "wheat", "carrots", "potatoes", "beetroots", "fern", "tall_grass", "azalea", "lily", "sweet_berry",
            "dandelion", "poppy", "daisy", "bluet", "cornflower", "tulip", "allium", "stem", "mushroom", "barrier", "sugar_cane", "stonecutter", "grindstone", "cobweb", "anvil", "lilac", "peony",
            "rose_bush", "sunflower", "dead_bush", "farmland", "dirt_path", "composter", "cauldron"};

    final int minX, minY, minZ, sizeX, sizeY, sizeZ;
    private final short[] cells;
    private final List<String> names = new ArrayList<>();
    private final Map<String, Short> index = new HashMap<>();

    HubCanvas(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        sizeX = maxX - minX + 1;
        sizeY = maxY - minY + 1;
        sizeZ = maxZ - minZ + 1;
        cells = new short[sizeX * sizeY * sizeZ];
        names.add(null);
    }

    private int cell(int x, int y, int z) {
        int a = x - minX;
        int b = y - minY;
        int c = z - minZ;
        return a < 0 || b < 0 || c < 0 || a >= sizeX || b >= sizeY || c >= sizeZ ? -1 : (b * sizeZ + c) * sizeX + a;
    }

    /** The block at a place, or null for air and for everything outside the box. */
    String at(int x, int y, int z) {
        int i = cell(x, y, z);
        return i < 0 ? null : names.get(cells[i]);
    }

    /** Puts a block, or air for null. Outside the box nothing happens. */
    void set(int x, int y, int z, String block) {
        int i = cell(x, y, z);
        if (i < 0) return;
        if (block == null) {
            cells[i] = 0;
            return;
        }
        Short n = index.get(block);
        if (n == null) {
            n = (short) names.size();
            names.add(block);
            index.put(block, n);
        }
        cells[i] = n;
    }

    /** Puts a block only where nothing is yet. */
    void add(int x, int y, int z, String block) {
        if (at(x, y, z) == null) set(x, y, z, block);
    }

    void fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(x, y, z, block);
        }
    }

    int count() {
        int n = 0;
        for (short c : cells) if (c != 0) n++;
        return n;
    }

    // ---- chance that is the same every time

    static double chance(int x, int y, int z) {
        long h = x * 73856093L ^ y * 19349663L ^ z * 83492791L;
        h = (h ^ (h >>> 13)) * 0x5bd1e9955bd1e995L;
        h ^= h >>> 29;
        h *= 0x5bd1e9955bd1e995L;
        h ^= h >>> 32;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    /** Smooth hills between 0 and 1. */
    static double noise(double x, double z) {
        int ix = (int) Math.floor(x);
        int iz = (int) Math.floor(z);
        double fx = x - ix;
        double fz = z - iz;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = chance(ix, 7, iz) * (1 - fx) + chance(ix + 1, 7, iz) * fx;
        double b = chance(ix, 7, iz + 1) * (1 - fx) + chance(ix + 1, 7, iz + 1) * fx;
        return a * (1 - fz) + b * fz;
    }

    /** Hills with smaller hills on them, between 0 and 1. */
    static double hills(double x, double z) {
        return noise(x, z) * 0.6 + noise(x * 2.1 + 40, z * 2.1) * 0.27 + noise(x * 4.3, z * 4.3 + 70) * 0.13;
    }

    /** One of the names; the same place always gets the same one. A name that is given twice comes twice as often. */
    static String pick(int x, int y, int z, String... from) {
        return from[(int) (chance(x, y, z) * from.length)];
    }

    // ---- what the game would work out by itself

    private static String name(String block) {
        int i = block.indexOf('[');
        return i < 0 ? block : block.substring(0, i);
    }

    private static String value(String block, String key, String otherwise) {
        int i = block.indexOf('[');
        if (i < 0) return otherwise;
        for (String part : block.substring(i + 1, block.length() - 1).split(",")) if (part.startsWith(key + "=")) return part.substring(key.length() + 1);
        return otherwise;
    }

    static boolean full(String block) {
        if (block == null) return false;
        String n = name(block);
        if (n.equals("mushroom_stem")) return true;
        return Arrays.stream(THIN).noneMatch(n::contains);
    }

    void join() {
        for (int y = minY; y < minY + sizeY; y++) {
            for (int z = minZ; z < minZ + sizeZ; z++) {
                for (int x = minX; x < minX + sizeX; x++) {
                    String b = at(x, y, z);
                    if (b == null) continue;
                    String n = name(b);
                    if (n.endsWith("_stairs")) set(x, y, z, stairs(x, y, z, b, n));
                    else if (n.endsWith("_fence") || n.endsWith("glass_pane") || n.endsWith("_wall") || n.equals("iron_bars")) set(x, y, z, connected(x, y, z, n));
                }
            }
        }
    }

    private String connected(int x, int y, int z, String n) {
        boolean wall = n.endsWith("_wall");
        StringBuilder out = new StringBuilder(n).append('[');
        boolean[] to = new boolean[4];
        for (int i = 0; i < 4; i++) {
            String o = at(x + STEPS[i][0], y, z + STEPS[i][1]);
            String other = o == null ? "" : name(o);
            to[i] = full(o) || (n.endsWith("_fence") ? other.endsWith("_fence") : other.endsWith("glass_pane") || other.equals("iron_bars") || other.endsWith("_wall"))
                    || other.endsWith("_fence_gate") && !n.endsWith("pane");
            out.append(i == 0 ? "" : ",").append(SIDES[i]).append('=').append(wall ? to[i] ? "low" : "none" : to[i]);
        }
        if (wall) out.append(",up=").append(!(to[0] && to[2] && !to[1] && !to[3] || to[1] && to[3] && !to[0] && !to[2]) || at(x, y + 1, z) != null);
        return out.append(']').toString();
    }

    private String stairs(int x, int y, int z, String b, String n) {
        String half = value(b, "half", "bottom");
        int f = side(value(b, "facing", "north"));
        String shape = "straight";
        String front = at(x + STEPS[f][0], y, z + STEPS[f][1]);
        String back = at(x - STEPS[f][0], y, z - STEPS[f][1]);
        int g = turns(front, f, half);
        if (g >= 0 && free(x, y, z, (g + 2) % 4, f, half)) shape = g == (f + 3) % 4 ? "outer_left" : "outer_right";
        else {
            g = turns(back, f, half);
            if (g >= 0 && free(x, y, z, g, f, half)) shape = g == (f + 3) % 4 ? "inner_left" : "inner_right";
        }
        return n + "[facing=" + SIDES[f] + ",half=" + half + ",shape=" + shape + "]";
    }

    private static int side(String name) {
        return Arrays.asList(SIDES).indexOf(name);
    }

    /** The way a neighbouring stair faces when it stands across, or -1. */
    private static int turns(String other, int f, String half) {
        if (other == null || !name(other).endsWith("_stairs") || !value(other, "half", "bottom").equals(half)) return -1;
        int g = side(value(other, "facing", "north"));
        return g % 2 == f % 2 ? -1 : g;
    }

    private boolean free(int x, int y, int z, int dir, int f, String half) {
        String o = at(x + STEPS[dir][0], y, z + STEPS[dir][1]);
        return o == null || !name(o).endsWith("_stairs") || side(value(o, "facing", "north")) != f || !value(o, "half", "bottom").equals(half);
    }

    /**
     * A corner of the canvas that is turned to one of the four sides, to draw a building once and place it any way round.
     * {@code u} runs along the front and {@code v} from the front to the back. In a block's text {f} is the way the front
     * looks, {b} the way back, {l} and {r} the ways in which u falls and grows, {au} and {av} the axes.
     */
    record Frame(HubCanvas canvas, int x, int y, int z, Front front) {

        void set(int u, int h, int v, String block) {
            canvas.set(x(u, v), y + h, z(u, v), block == null || block.indexOf('{') < 0 ? block : block.replace("{f}", front.f).replace("{b}", front.b)
                    .replace("{l}", front.l).replace("{r}", front.r).replace("{au}", front.sideways ? "z" : "x").replace("{av}", front.sideways ? "x" : "z"));
        }

        String at(int u, int h, int v) {
            return canvas.at(x(u, v), y + h, z(u, v));
        }

        void fill(int u1, int h1, int v1, int u2, int h2, int v2, String block) {
            for (int u = u1; u <= u2; u++) for (int h = h1; h <= h2; h++) for (int v = v1; v <= v2; v++) set(u, h, v, block);
        }

        int x(int u, int v) {
            return front.sideways ? x + (front == Front.EAST ? -v : v) : x + u;
        }

        int z(int u, int v) {
            return front.sideways ? z + u : z + (front == Front.SOUTH ? -v : v);
        }
    }

    /** The side a building looks at. */
    enum Front {
        SOUTH("south", "north", "west", "east", false, 0), EAST("east", "west", "north", "south", true, -90),
        WEST("west", "east", "north", "south", true, 90), NORTH("north", "south", "west", "east", false, 180);

        final String f, b, l, r;
        final boolean sideways;
        final float yaw;

        Front(String f, String b, String l, String r, boolean sideways, float yaw) {
            this.f = f;
            this.b = b;
            this.l = l;
            this.r = r;
            this.sideways = sideways;
            this.yaw = yaw;
        }
    }
}
