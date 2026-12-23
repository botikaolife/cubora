package com.mcserver.discordbot.game.hub;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The ready-made hub: a floating island with a plaza, twelve coloured alcoves for the game modes, a garden, and a bridge
 * to a second island for the endless parkour. Pure and always the same: it only says which block goes where, in the
 * words of {@code /setblock}. Only blocks whose name is the same from Minecraft 1.20.1 to the newest version are used.
 */
public final class HubPlan {

    /** One block. */
    public record Spot(int x, int y, int z, String block) { }

    /** Where a game mode's figure stands. {@code yaw} faces the plaza. */
    public record Pad(double x, double y, double z, float yaw, String colour) { }

    /** The ground. Players walk on {@code GROUND + 1}. */
    public static final int GROUND = 64;
    /** Middle of the parkour island, on the z axis. */
    public static final int PARKOUR_Z = -68;

    public static final int MIN_X = -80, MAX_X = 80, MIN_Y = 25, MAX_Y = 105, MIN_Z = -100, MAX_Z = 75;

    private static final int HALF = 18;
    private static final String[] COLOURS = {"lime", "light_blue", "cyan", "yellow", "orange", "red", "magenta", "purple", "blue", "pink", "white", "green"};
    private static final int[][] TREES = {{-31, -27}, {31, -27}, {-37, -8}, {37, -8}, {-34, 13}, {34, 13}, {-12, 33}, {12, 33}, {-34, 27}, {34, 27}, {-17, -34}, {17, -34}};
    private static final String[] FLOWERS = {"azure_bluet", "oxeye_daisy", "poppy", "allium", "blue_orchid", "fern", "fern", "fern", "pink_tulip", "white_tulip"};

    private enum Side { NORTH, WEST, EAST }

    private final Map<Long, Spot> blocks = new HashMap<>();
    private final List<Pad> pads = new ArrayList<>();

    private HubPlan() {
        island(0, 0, 46, 24, true);
        island(0, PARKOUR_Z, 14, 13, true);
        rocks();
        plaza();
        fountain();
        // The middle of each side first, so a server with few game modes still looks complete.
        for (int c : new int[] {-7, 7}) alcove(Side.NORTH, c);
        for (int c : new int[] {0, -7, 7, -14}) {
            alcove(Side.WEST, c);
            alcove(Side.EAST, c);
        }
        for (int c : new int[] {-14, 14}) alcove(Side.NORTH, c);
        roofs();
        gate();
        for (int sx : new int[] {-1, 1}) tower(sx * 21, -21);
        for (int sx : new int[] {-1, 1}) obelisk(sx * 20, 14);
        bridge();
        parkourIsland();
        garden();
        for (int[] t : TREES) tree(t[0], t[1], 5 + Math.floorMod(t[0] * 7 + t[1], 3));
        plants();
    }

    private static final class Holder {
        static final HubPlan PLAN = new HubPlan();
    }

    public static HubPlan get() {
        return Holder.PLAN;
    }

    /** Every block, from the bottom up. */
    public List<Spot> spots() {
        List<Spot> out = new ArrayList<>(blocks.values());
        out.sort(Comparator.comparingInt(Spot::y).thenComparingInt(s -> s.x() >> 4).thenComparingInt(s -> s.z() >> 4).thenComparingInt(Spot::x).thenComparingInt(Spot::z));
        return out;
    }

    /** The block of the plan at a place, or null for air. */
    public String at(int x, int y, int z) {
        Spot s = blocks.get(key(x, y, z));
        return s == null ? null : s.block();
    }

    /** Places for the game modes, the best ones first. */
    public List<Pad> pads() {
        return List.copyOf(pads);
    }

    private static long key(int x, int y, int z) {
        return ((long) (x + 512) << 32) | ((long) (y + 512) << 16) | (z + 512);
    }

    private void set(int x, int y, int z, String block) {
        if (block == null) blocks.remove(key(x, y, z));
        else blocks.put(key(x, y, z), new Spot(x, y, z, block));
    }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(x, y, z, block);
        }
    }

    // ---- chance that is the same every time

    private static double chance(int x, int y, int z) {
        long h = x * 73856093L ^ y * 19349663L ^ z * 83492791L;
        h = (h ^ (h >>> 13)) * 0x5bd1e9955bd1e995L;
        h ^= h >>> 29;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    /** Smooth hills between 0 and 1. */
    private static double noise(double x, double z) {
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

    // ---- land

    private void island(int cx, int cz, int radius, int depth, boolean grass) {
        for (int x = cx - radius - 6; x <= cx + radius + 6; x++) {
            for (int z = cz - radius - 6; z <= cz + radius + 6; z++) {
                double r = Math.hypot(x - cx, z - cz) / radius + (noise(x / 8.0, z / 8.0) - 0.5) * 0.22;
                if (r >= 1) continue;
                int down = (int) (Math.pow(1 - r, 0.75) * depth + noise(x / 4.0 + 50, z / 4.0) * 5 + chance(x, 1, z) * 2) + 1;
                for (int i = 0; i <= down; i++) set(x, GROUND - i, z, i == 0 ? "grass_block" : i <= 2 && i < down ? "dirt" : rock(x, GROUND - i, z));
            }
        }
    }

    private static String rock(int x, int y, int z) {
        double n = noise(x / 5.0 + y / 4.0, z / 5.0 - y / 3.0);
        return n < 0.25 ? "andesite" : n < 0.4 ? "cobblestone" : n > 0.8 ? "tuff" : n > 0.68 ? "mossy_cobblestone" : "stone";
    }

    /** Small pieces of land around the hub, some with a tree. */
    private void rocks() {
        int[][] all = {{-62, 58, -30, 6}, {60, 70, -36, 7}, {-66, 74, 12, 5}, {66, 54, 16, 6}, {-40, 52, 54, 7}, {42, 72, 52, 5}, {-38, 78, -64, 5}, {40, 60, -70, 6}};
        for (int[] r : all) {
            for (int x = -r[3] - 1; x <= r[3] + 1; x++) {
                for (int z = -r[3] - 1; z <= r[3] + 1; z++) {
                    double d = Math.hypot(x, z) / r[3] + (chance(x + r[0], 3, z + r[2]) - 0.5) * 0.25;
                    if (d >= 1) continue;
                    int down = (int) ((1 - d) * r[3] * 1.4 + chance(x, 5, z) * 2);
                    for (int i = 0; i <= down; i++) set(r[0] + x, r[1] - i, r[2] + z, i == 0 ? "grass_block" : i == 1 && down > 1 ? "dirt" : rock(r[0] + x, r[1] - i, r[2] + z));
                }
            }
            if (r[3] >= 6) tree(r[0], r[1], r[2], 4);
        }
    }

    // ---- plaza

    private static boolean onPlaza(int x, int z) {
        return Math.abs(x) <= HALF && z >= -HALF && z <= HALF && !(z > 0 && Math.abs(x) + z > 30);
    }

    private void plaza() {
        for (int x = -HALF; x <= HALF; x++) {
            for (int z = -HALF; z <= HALF; z++) {
                if (!onPlaza(x, z)) continue;
                double r = Math.hypot(x, z);
                boolean edge = !onPlaza(x, z + 1) || !onPlaza(x + 1, z) || !onPlaza(x - 1, z) || !onPlaza(x, z - 1);
                String b;
                if (edge) b = "polished_deepslate";
                else if (r > 12.5 && r <= 13.5 || r > 6.5 && r <= 7.5) b = "deepslate_tiles";
                else if (r > 7.5 && r <= 12.5 && (x == 0 || z == 0)) b = Math.abs(x + z) % 2 == 0 ? "sea_lantern" : "polished_deepslate";
                else if (r > 7.5 && r <= 12.5 && Math.abs(x) == Math.abs(z)) b = "deepslate_tiles";
                else if (r > 7.5 && r <= 12.5) b = "smooth_quartz";
                else if (r > 13.5) b = Math.floorMod(x + z, 6) == 0 || Math.floorMod(x - z, 6) == 0 ? "polished_andesite" : "smooth_stone";
                else b = "polished_diorite";
                set(x, GROUND, z, b);
                set(x, GROUND - 1, z, "stone_bricks");
            }
        }
        // The first thing a player stands on.
        for (int x = -2; x <= 2; x++) for (int z = 13; z <= 17; z++) set(x, GROUND, z, Math.abs(x) == 2 || z == 13 || z == 17 ? "polished_deepslate" : x == 0 && z == 15 ? "sea_lantern" : "chiseled_quartz_block");
    }

    private void fountain() {
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                double r = Math.hypot(x, z);
                if (r > 5.2) continue;
                set(x, GROUND, z, r < 1 || Math.abs(x) == 2 && Math.abs(z) == 2 ? "sea_lantern" : "prismarine_bricks");
                set(x, GROUND + 1, z, r > 4.1 ? "quartz_bricks" : "water");
            }
        }
        fill(0, GROUND + 1, 0, 0, GROUND + 4, 0, "quartz_pillar");
        set(0, GROUND + 5, 0, "water");
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            set(d[0], GROUND + 5, d[1], "water[level=1]");
            for (int y = GROUND + 2; y <= GROUND + 4; y++) set(d[0], y, d[1], "water[level=8]");
        }
        // The floating crystal.
        int cy = GROUND + 14;
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                for (int y = -5; y <= 5; y++) {
                    double d = Math.abs(x) + Math.abs(z) + Math.abs(y) * 0.6;
                    if (d <= 1.3) set(x, cy + y, z, "sea_lantern");
                    else if (d <= 3.1) set(x, cy + y, z, chance(x, y, z) < 0.35 ? "amethyst_block" : chance(z, y, x) < 0.5 ? "light_blue_stained_glass" : "purple_stained_glass");
                }
            }
        }
    }

    // ---- the alcoves. u runs along the wall, v away from the plaza: 0 is the front, 4 the back wall.

    private void put(Side side, int u, int v, int y, String block) {
        int out = HALF + v;
        switch (side) {
            case NORTH -> set(u, y, -out, block);
            case WEST -> set(-out, y, u, block);
            case EAST -> set(out, y, u, block);
        }
    }

    /** The direction that points from the wall to the plaza. */
    private static String inward(Side side) {
        return side == Side.NORTH ? "south" : side == Side.WEST ? "east" : "west";
    }

    private static String outward(Side side) {
        return side == Side.NORTH ? "north" : side == Side.WEST ? "west" : "east";
    }

    /** The direction in which u grows, or the one in which it falls. */
    private static String along(Side side, boolean up) {
        return side == Side.NORTH ? up ? "east" : "west" : up ? "south" : "north";
    }

    private void alcove(Side side, int c) {
        String colour = COLOURS[pads.size() % COLOURS.length];
        int g = GROUND;
        for (int u = -3; u <= 3; u++) {
            for (int v = 0; v <= 5; v++) {
                for (int y = g - 3; y < g; y++) put(side, c + u, v, y, "stone_bricks");
                boolean carpet = Math.abs(u) <= 1 && v <= 3;
                put(side, c + u, v, g, carpet ? colour + "_concrete" : "polished_deepslate");
                boolean wall = Math.abs(u) == 3 || v >= 4;
                for (int y = 1; y <= 5; y++) {
                    String b = null;
                    if (Math.abs(u) == 3 && v == 0) b = y == 1 ? "chiseled_quartz_block" : "quartz_pillar";
                    else if (v == 5) b = Math.abs(u) <= 1 && y >= 2 && y <= 4 ? "sea_lantern" : "quartz_bricks";
                    else if (v == 4 && Math.abs(u) <= 1 && y >= 2 && y <= 4) b = colour + "_stained_glass";
                    else if (wall) b = y == 1 ? "polished_deepslate" : v == 4 ? colour + "_terracotta" : "quartz_bricks";
                    put(side, c + u, v, g + y, b);
                }
                put(side, c + u, v, g + 6, "quartz_bricks");
            }
        }
        put(side, c - 2, 0, g + 5, "quartz_stairs[half=top,facing=" + along(side, false) + "]");
        put(side, c + 2, 0, g + 5, "quartz_stairs[half=top,facing=" + along(side, true) + "]");
        put(side, c - 2, 2, g + 5, "lantern[hanging=true]");
        put(side, c + 2, 2, g + 5, "lantern[hanging=true]");
        put(side, c, 2, g + 1, "smooth_quartz_slab");
        for (int u : new int[] {-1, 1}) put(side, c + u, 3, g + 1, "potted_" + (u < 0 ? "azalea_bush" : "flowering_azalea_bush"));
        for (int u : new int[] {-3, 3}) put(side, c + u, -1, g + 4, colour + "_wall_banner[facing=" + inward(side) + "]");
        double at = HALF + 2 + 0.5;
        pads.add(switch (side) {
            case NORTH -> new Pad(c + 0.5, g + 1.5, -at + 1, 0, colour);
            case WEST -> new Pad(-at + 1, g + 1.5, c + 0.5, -90, colour);
            case EAST -> new Pad(at, g + 1.5, c + 0.5, 90, colour);
        });
    }

    /** One long gable over each row of alcoves. */
    private void roofs() {
        for (Side side : Side.values()) {
            int from = -17;
            int to = side == Side.NORTH ? 17 : 10;
            for (int u = from; u <= to; u++) {
                for (int step = 0; step <= 3; step++) {
                    int y = GROUND + 7 + step;
                    put(side, u, -1 + step, y, "dark_prismarine_stairs[facing=" + outward(side) + "]");
                    put(side, u, 6 - step, y, "dark_prismarine_stairs[facing=" + inward(side) + "]");
                    for (int v = step; v <= 5 - step; v++) put(side, u, v, y, "quartz_bricks");
                }
                put(side, u, 2, GROUND + 11, "dark_prismarine_slab");
                put(side, u, 3, GROUND + 11, "dark_prismarine_slab");
            }
        }
    }

    /** The passage to the parkour, with a tall front. */
    private void gate() {
        int g = GROUND;
        for (int x = -3; x <= 3; x++) {
            for (int z = -HALF - 5; z <= -HALF; z++) {
                for (int y = g - 3; y < g; y++) set(x, y, z, "stone_bricks");
                set(x, g, z, Math.abs(x) == 3 ? "polished_deepslate" : x == 0 ? "sea_lantern" : "smooth_quartz");
                for (int y = g + 1; y <= g + 16; y++) set(x, y, z, null);
                if (Math.abs(x) == 3) fill(x, g + 1, z, x, g + 7, z, "quartz_bricks");
                fill(x, g + 8, z, x, g + 13, z, "quartz_bricks");
            }
            set(x, g + 8, -HALF + 1, null);
            set(x, g + 7, -HALF + 1, null);
        }
        for (int z : new int[] {-HALF, -HALF - 5}) {
            for (int x : new int[] {-3, 3}) {
                fill(x, g + 1, z, x, g + 13, z, "quartz_pillar");
                set(x, g + 1, z, "chiseled_quartz_block");
            }
            set(-2, g + 7, z, "quartz_stairs[half=top,facing=west]");
            set(2, g + 7, z, "quartz_stairs[half=top,facing=east]");
            // A round window that glows.
            for (int x = -2; x <= 2; x++) {
                for (int y = -2; y <= 2; y++) {
                    int d = x * x + y * y;
                    if (d <= 5) set(x, g + 11, z, "sea_lantern");
                    if (d <= 5) set(x, g + 11 + y, z, d <= 1 ? "sea_lantern" : "light_blue_stained_glass");
                }
            }
        }
        pyramid(0, -HALF - 3, 5, 4, g + 14);
        for (int z : new int[] {-HALF - 1, -HALF - 4}) {
            set(-1, g + 7, z, "lantern[hanging=true]");
            set(1, g + 7, z, "lantern[hanging=true]");
        }
    }

    /** A four-sided roof. */
    private void pyramid(int cx, int cz, int rx, int rz, int y) {
        for (int i = 0; rx - i >= 0 && rz - i >= 0; i++) {
            int a = rx - i;
            int b = rz - i;
            for (int x = -a; x <= a; x++) {
                for (int z = -b; z <= b; z++) {
                    boolean ex = Math.abs(x) == a;
                    boolean ez = Math.abs(z) == b;
                    String s = "dark_prismarine";
                    if (ez) s = "dark_prismarine_stairs[facing=" + (z < 0 ? "south" : "north") + (ex ? ",shape=" + (x < 0 == z < 0 ? "outer_left" : "outer_right") : "") + "]";
                    else if (ex) s = "dark_prismarine_stairs[facing=" + (x < 0 ? "east" : "west") + "]";
                    if (a == 0 || b == 0) s = "dark_prismarine_slab";
                    set(cx + x, y + i, cz + z, s);
                }
            }
        }
    }

    private void tower(int cx, int cz) {
        int g = GROUND;
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                boolean corner = Math.abs(x) == 3 && Math.abs(z) == 3;
                boolean wall = Math.abs(x) == 3 || Math.abs(z) == 3;
                for (int y = g - 4; y <= g + 17; y++) {
                    String b = y <= g ? "stone_bricks" : corner ? "quartz_pillar" : wall ? "quartz_bricks" : null;
                    if (wall && !corner && (y == g + 1 || y == g + 12 || y == g + 17)) b = "polished_deepslate";
                    boolean middle = Math.abs(x) <= 1 && Math.abs(z) == 3 || Math.abs(z) <= 1 && Math.abs(x) == 3;
                    if (middle && y >= g + 13 && y <= g + 16) b = x == 0 || z == 0 ? "light_blue_stained_glass" : "white_stained_glass";
                    set(cx + x, y, cz + z, b);
                }
            }
        }
        fill(cx - 2, g + 12, cz - 2, cx + 2, g + 12, cz + 2, "polished_deepslate");
        fill(cx - 1, g + 13, cz - 1, cx + 1, g + 13, cz + 1, "sea_lantern");
        pyramid(cx, cz, 4, 4, g + 18);
        set(cx, g + 23, cz, "lightning_rod");
    }

    private void obelisk(int x, int z) {
        fill(x - 1, GROUND, z - 1, x + 1, GROUND, z + 1, "polished_deepslate");
        fill(x - 1, GROUND - 2, z - 1, x + 1, GROUND - 1, z + 1, "stone_bricks");
        set(x, GROUND + 1, z, "chiseled_quartz_block");
        fill(x, GROUND + 2, z, x, GROUND + 4, z, "quartz_pillar");
        set(x, GROUND + 5, z, "sea_lantern");
        set(x, GROUND + 6, z, "dark_prismarine_slab");
        set(x, GROUND + 5, z - 1, "dark_prismarine_stairs[half=top,facing=south]");
        set(x, GROUND + 5, z + 1, "dark_prismarine_stairs[half=top,facing=north]");
    }

    // ---- to the parkour

    private void bridge() {
        int from = -HALF - 6;
        int to = PARKOUR_Z + 11;
        for (int z = from; z >= to; z--) {
            boolean post = Math.floorMod(z, 6) == 0;
            for (int x = -3; x <= 3; x++) {
                boolean rail = Math.abs(x) == 3;
                set(x, GROUND, z, rail ? "stone_bricks" : x == 0 ? "stripped_spruce_log[axis=z]" : "spruce_planks");
                for (int y = GROUND + 1; y <= GROUND + 5; y++) set(x, y, z, null);
                if (!rail) continue;
                // On the island the way is open to both sides.
                if (z > -42 && !post) continue;
                boolean open = z > -42;
                set(x, GROUND + 1, z, post ? "polished_deepslate" : "spruce_fence[north=true,south=true]");
                if (post) {
                    set(x, GROUND + 2, z, "spruce_fence");
                    set(x, GROUND + 3, z, "lantern");
                } else if (!open) {
                    String arch = "stone_brick_stairs[half=top,facing=" + (x < 0 ? "east" : "west") + "]";
                    set(x, GROUND - 1, z, arch);
                }
            }
        }
    }

    private void parkourIsland() {
        String[] rings = {"gold_block", "white_concrete", "light_blue_concrete", "white_concrete", "blue_concrete", "white_concrete", "purple_concrete", "polished_deepslate"};
        for (int x = -7; x <= 7; x++) {
            for (int z = -7; z <= 7; z++) {
                double r = Math.hypot(x, z);
                if (r > 7.4) continue;
                set(x, GROUND, PARKOUR_Z + z, rings[(int) Math.round(r)]);
                set(x, GROUND - 1, PARKOUR_Z + z, "stone_bricks");
            }
        }
        set(0, GROUND + 1, PARKOUR_Z, "light_weighted_pressure_plate");
        for (int[] p : new int[][] {{-6, -6}, {6, -6}, {-6, 6}, {6, 6}}) {
            fill(p[0], GROUND, PARKOUR_Z + p[1], p[0], GROUND + 1, PARKOUR_Z + p[1], "polished_deepslate");
            set(p[0], GROUND + 2, PARKOUR_Z + p[1], "sea_lantern");
            set(p[0], GROUND + 3, PARKOUR_Z + p[1], "dark_prismarine_slab");
        }
    }

    // ---- green

    private void garden() {
        // The way south, to a place with a view.
        for (int z = HALF + 1; z <= 40; z++) {
            for (int x = -3; x <= 3; x++) set(x, GROUND, z, Math.abs(x) == 3 ? "stone_bricks" : chance(x, 9, z) < 0.3 ? "polished_andesite" : chance(x, 9, z) < 0.45 ? "andesite" : "smooth_stone");
            if (z % 6 == 0) {
                for (int x : new int[] {-4, 4}) {
                    set(x, GROUND + 1, z, "polished_deepslate");
                    set(x, GROUND + 2, z, "dark_oak_fence");
                    set(x, GROUND + 3, z, "dark_oak_fence");
                    set(x, GROUND + 4, z, "lantern");
                }
            }
        }
        // Benches that look at the way.
        for (int z : new int[] {21, 22, 27, 28}) {
            set(-5, GROUND + 1, z, "dark_oak_stairs[facing=west]");
            set(5, GROUND + 1, z, "dark_oak_stairs[facing=east]");
        }
        // A pond on one side ...
        for (int x = -7; x <= 7; x++) {
            for (int z = -6; z <= 6; z++) {
                double r = Math.hypot(x / 1.25, z) + (noise(x / 3.0 + 20, z / 3.0) - 0.5) * 1.6;
                if (r > 5.4) continue;
                set(-21 + x, GROUND, 25 + z, r > 4.4 ? (chance(x, 2, z) < 0.5 ? "mossy_cobblestone" : "stone") : "water");
                set(-21 + x, GROUND - 1, 25 + z, r > 3.4 ? "stone" : chance(x, 4, z) < 0.12 ? "sea_lantern" : "sand");
                set(-21 + x, GROUND - 2, 25 + z, "stone");
                if (r < 4 && chance(x, 6, z) < 0.16) set(-21 + x, GROUND + 1, 25 + z, "lily_pad");
            }
        }
        // ... and a pavilion on the other.
        int px = 21;
        int pz = 25;
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                if (Math.abs(x) + Math.abs(z) > 6) continue;
                set(px + x, GROUND, pz + z, Math.abs(x) + Math.abs(z) == 6 || Math.abs(x) == 4 || Math.abs(z) == 4 ? "polished_deepslate" : (x + z & 1) == 0 ? "smooth_quartz" : "polished_diorite");
                set(px + x, GROUND + 5, pz + z, "quartz_bricks");
            }
        }
        for (int[] p : new int[][] {{-4, -2}, {-4, 2}, {4, -2}, {4, 2}, {-2, -4}, {2, -4}, {-2, 4}, {2, 4}}) fill(px + p[0], GROUND + 1, pz + p[1], px + p[0], GROUND + 4, pz + p[1], "quartz_pillar");
        pyramid(px, pz, 5, 5, GROUND + 6);
        set(px, GROUND + 4, pz, "lantern[hanging=true]");
        set(px, GROUND + 1, pz, "potted_cherry_sapling");
    }

    private void tree(int x, int z, int height) {
        tree(x, GROUND, z, height);
    }

    /** A cherry tree standing on the block at {@code y}. */
    private void tree(int x, int y, int z, int height) {
        fill(x, y + 1, z, x, y + height, z, "cherry_log");
        boolean way = chance(x, 11, z) < 0.5;
        for (int s : new int[] {-1, 1}) {
            for (int i = 1; i <= 2; i++) set(x + (way ? s * i : 0), y + height - 1 + (i == 2 ? 1 : 0), z + (way ? 0 : s * i), i == 1 ? "cherry_log[axis=" + (way ? "x" : "z") + "]" : "cherry_log");
        }
        int top = y + height + 1;
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                for (int dy = -2; dy <= 3; dy++) {
                    double d = Math.sqrt(dx * dx / 20.0 + dz * dz / 20.0 + dy * dy / (dy < 0 ? 4.0 : 9.0));
                    if (d > 0.92 + chance(x + dx, top + dy, z + dz) * 0.16) continue;
                    leaf(x + dx, top + dy, z + dz);
                    // Blossoms that hang down.
                    if (dy <= 0 && d > 0.75 && chance(x + dx, 13, z + dz) < 0.3) leaf(x + dx, top + dy - 1, z + dz);
                }
            }
        }
    }

    private void leaf(int x, int y, int z) {
        if (at(x, y, z) == null) set(x, y, z, "cherry_leaves[persistent=true]");
    }

    private void plants() {
        for (Spot s : new ArrayList<>(blocks.values())) {
            if (!s.block().equals("grass_block") || at(s.x(), s.y() + 1, s.z()) != null) continue;
            double c = chance(s.x(), 17, s.z());
            boolean blossoms = false;
            for (int up = 3; up <= 9 && !blossoms; up++) {
                String above = at(s.x(), s.y() + up, s.z());
                blossoms = above != null && above.startsWith("cherry_leaves");
            }
            String b = null;
            if (blossoms && c < 0.55) b = "pink_petals[flower_amount=" + (1 + (int) (c * 7)) + ",facing=" + (c < 0.2 ? "north" : c < 0.35 ? "east" : "south") + "]";
            else if (c < 0.1) b = FLOWERS[(int) (c * 100) % FLOWERS.length];
            else if (c > 0.985) b = "flowering_azalea";
            if (b != null) set(s.x(), s.y() + 1, s.z(), b);
        }
    }
}
