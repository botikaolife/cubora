package com.mcserver.discordbot.game.hub;

import static com.mcserver.discordbot.game.hub.HubCanvas.chance;
import static com.mcserver.discordbot.game.hub.HubCanvas.hills;
import static com.mcserver.discordbot.game.hub.HubCanvas.pick;

import com.mcserver.discordbot.game.hub.HubCanvas.Frame;
import com.mcserver.discordbot.game.hub.HubCanvas.Front;

import java.util.ArrayList;
import java.util.List;

/**
 * The ready-made hub: a village in a valley with forest all around it. Players arrive on a round terrace in the south,
 * with the figures of all game modes side by side in a half circle around them and the start of the endless parkour in
 * the middle. Stairs lead down to the village: an old oak on the square, houses with stalls, homes, fields, a barn, two
 * mills, a river, and a clearing with old pillars behind the clock tower. Pure and always the same: it only says
 * which block goes where, in the words of {@code /setblock}. Only blocks whose name is the same from Minecraft 1.20.1
 * to the newest version are used. A plan takes a second to work out and some memory, so nobody should keep one.
 */
public final class HubPlan {

    /** Where a game mode's figure stands. {@code yaw} faces the street. */
    public record Pad(double x, double y, double z, float yaw, String colour) { }

    /** The ground of the village. Players walk on {@code GROUND + 1}. */
    public static final int GROUND = 64;
    /** Goes up when the plan changes so much that hubs which stand already are built anew. */
    public static final int VERSION = 3;
    /** Middle of the terrace where players arrive, on the z axis; its floor is {@code TERRACE} above the ground. */
    private static final int ARRIVAL_Z = 67;
    private static final int TERRACE = 4;
    private static final int TERRACE_RADIUS = 13;
    /** The start plate of the parkour, on the z axis. */
    public static final int PARKOUR_Z = 56;
    public static final int PARKOUR_Y = GROUND + TERRACE + 1;
    /** The clearing with the pillars in the north. */
    private static final int RUIN_Z = -84;
    /** How far the figures stand from the middle of the terrace, and the angles between them, seen from there. */
    private static final double RING = 10.5;
    private static final double FIRST = 28, STEP = 16;

    public static final int MIN_X = -136, MAX_X = 136, MIN_Y = 25, MAX_Y = 125, MIN_Z = -150, MAX_Z = 122;

    /** Where players arrive, looking at the parkour, the figures and the village behind them. */
    public static final Pad SPAWN = new Pad(0.5, PARKOUR_Y, ARRIVAL_Z + 0.5, 180, "");
    /** The floating welcome text. */
    public static final Pad WELCOME = new Pad(0.5, PARKOUR_Y + 5.2, PARKOUR_Z - 1.5, 0, "");
    /** The figure that starts the parkour, beside its plate. */
    public static final Pad PARKOUR_FIGURE = new Pad(-2.5, PARKOUR_Y + 1, PARKOUR_Z + 0.5, 0, "light_blue");

    private static final String[] COLOURS = {"lime", "light_blue", "cyan", "yellow", "orange", "red", "magenta", "purple", "blue", "pink", "white", "green"};

    /** One for each figure; the first twelve are those of the stalls. */
    private static final String[] PADS = {"lime", "light_blue", "cyan", "yellow", "orange", "red", "magenta", "purple", "blue", "pink", "white", "green", "brown", "light_gray", "gray", "black"};
    /** Goes up when something small is added that hubs which stand already get too, see {@link #added}. */
    public static final int ADDED = 1;
    /** How many figures had a place before {@link #ADDED} was 1. */
    private static final int OLD_PADS = 12;
    /** Plates that throw players: x, floor, z. Two on the terrace, two on the road through the village. */
    private static final int[][] LAUNCH = {{-3, GROUND + TERRACE, 71}, {3, GROUND + TERRACE, 71}, {0, GROUND, 20}, {0, GROUND, -19}};

    /** Something at a place, looking one way. */
    private record Site(int x, int z, Front front) {
        Frame frame(HubCanvas c, int up) {
            return new Frame(c, x, GROUND + up, z, front);
        }
    }

    /** Houses with an open stall, each in a colour of its own. */
    private static final Site[] STALLS = {
        new Site(-12, -25, Front.SOUTH), new Site(12, -25, Front.SOUTH), new Site(-26, 0, Front.EAST), new Site(26, 1, Front.WEST),
        new Site(-24, -13, Front.EAST), new Site(24, -12, Front.WEST), new Site(-24, 13, Front.EAST), new Site(24, 14, Front.WEST),
        new Site(-26, -27, Front.SOUTH), new Site(26, -28, Front.SOUTH), new Site(-20, 26, Front.EAST), new Site(20, 27, Front.WEST),
    };
    private static final Site[] HOMES = {
        new Site(-46, -22, Front.EAST), new Site(47, -20, Front.WEST), new Site(-44, -41, Front.SOUTH), new Site(42, -44, Front.SOUTH), new Site(-19, -48, Front.EAST),
        new Site(21, -52, Front.WEST), new Site(-34, 57, Front.NORTH), new Site(35, 58, Front.NORTH), new Site(-62, -6, Front.EAST),
    };

    /** Roads as x1, z1, x2, z2 and half their width. */
    private static final double[][] ROADS = {
        {0, 62, 0, 14, 2.6}, {0, -14, 0, -78, 2.4}, {-14, -6, -21, -6, 2}, {-14, 6, -20, 6.5, 2}, {14, -6, 21, -5, 2}, {14, 7, 20, 7, 2},
        {-17, -16, -22, -20, 2}, {17, -16, 22, -20, 2}, {-6, -18, -28, -20.5, 2.2}, {6, -18, 28, -21, 2.2}, {-10, 13, -15, 30, 2.2}, {10, 13, 15, 31, 2.2},
        {-15, 31, 15, 31, 1.7}, {-21, 6.5, -58, 7, 1.7}, {21, 7.5, 62, 7.5, 1.7}, {-28, -20.5, -42, -19, 1.5}, {28, -21, 43, -17, 1.5}, {-39, -19, -40, -36, 1.4},
        {-44, 7, -56, -4, 1.4}, {39, -18, 42, -38, 1.4}, {0, -46, -15, -47, 1.4}, {0, -50, 17, -51, 1.4}, {0, 49.5, -34, 54, 1.5}, {0, 49.5, 35, 55, 1.5}, {62, 7.5, 74, -10, 1.6},
        {36, 7.5, 40, 30, 1.5}, {-40, -36, -56, -44, 1.3}, {58, 7.5, 57, -3, 1.6},
    };
    /** Even ground as x1, z1, x2, z2, height and how far the land takes to reach it. */
    private static final double[][] EVEN = {
        {-36, -36, 36, 34, 0, 14}, {-58, -30, 60, 34, 0, 12}, {-78, 6, -40, 32, 0, 10}, {38, 4, 82, 34, 0, 10}, {-50, -50, -36, -34, 1, 8}, {36, -53, 48, -36, 1, 8}, {-28, -54, 28, -40, 0, 8},
        {-41, 54, -27, 66, 2, 8}, {28, 54, 42, 67, 2, 8}, {48, -22, 66, 2, 0, 6}, {68, -18, 84, -4, 4, 8}, {-72, -12, -60, 0, 1, 7}, {-64, -50, -52, -40, 3, 8}, {-12, 55, 12, 80, TERRACE, 7},
        {-14, RUIN_Z - 14, 14, RUIN_Z + 14, 0, 30},
    };
    private static final int RIVER_FROM = -96, LAKE_X = 84, LAKE_Z = 43;

    private final HubCanvas c = new HubCanvas(MIN_X, MIN_Y, MIN_Z, MAX_X, MAX_Y, MAX_Z);
    private final HubNature nature = new HubNature(c);
    private final int[][] land = new int[MAX_X - MIN_X + 1][MAX_Z - MIN_Z + 1];
    private final boolean[][] kept = new boolean[MAX_X - MIN_X + 1][MAX_Z - MIN_Z + 1];

    private HubPlan() {
        shape();
        ground();
        roads();
        square();
        for (int i = 0; i < STALLS.length; i++) HubBuildings.house(STALLS[i].frame(c, 0), HubBuildings.LOOKS[(i * 3 + i / 4) % HubBuildings.LOOKS.length], COLOURS[i]);
        for (int i = 0; i < HOMES.length; i++) HubBuildings.house(HOMES[i].frame(c, height(HOMES[i].x(), HOMES[i].z())), HubBuildings.LOOKS[(i * 2 + 1) % HubBuildings.LOOKS.length], null);
        HubBuildings.clockTower(c, 0, GROUND, -33);
        fields();
        HubBuildings.barn(new Frame(c, 57, GROUND, -5, Front.SOUTH));
        HubBuildings.windmill(c, 76, GROUND + 4, -11);
        watermill();
        waterfall();
        bridge();
        arrival();
        ruin();
        lumber();
        lamps();
        launchPads();
        forest();
        plants();
        border();
        c.join();
    }

    /** Works the whole hub out anew. */
    public static HubPlan make() {
        return new HubPlan();
    }

    /** Places for the game modes, side by side around the arrival. The middle ones come first, one left, one right. */
    public static List<Pad> pads() {
        List<Pad> out = new ArrayList<>();
        for (int i = 0; i < PADS.length; i++) {
            double angle = Math.toRadians(FIRST + i / 2 * STEP);
            // Worked out for one side and mirrored, so that left and right are exactly alike.
            long x = Math.round(Math.sin(angle) * RING) * (i % 2 == 0 ? -1 : 1);
            long z = -Math.round(Math.cos(angle) * RING);
            out.add(new Pad(x + 0.5, PARKOUR_Y + 1, ARRIVAL_Z + z + 0.5, (float) Math.toDegrees(Math.atan2(x, -z)), PADS[i]));
        }
        return out;
    }

    /** The places of what came to the plan after its version 2, as x, y, z. */
    public static List<int[]> added() {
        List<int[]> out = new ArrayList<>();
        for (Pad p : pads().subList(OLD_PADS, PADS.length)) {
            int x = (int) Math.floor(p.x());
            int z = (int) Math.floor(p.z());
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (Math.abs(a) + Math.abs(b) < 2) out.add(new int[] {x + a, PARKOUR_Y - 1, z + b});
            out.add(new int[] {x, PARKOUR_Y, z});
        }
        for (int[] l : LAUNCH) for (int up = 0; up <= 1; up++) out.add(new int[] {l[0], l[1] + up, l[2]});
        return out;
    }

    private void launchPads() {
        for (int[] l : LAUNCH) {
            c.set(l[0], l[1], l[2], "emerald_block");
            c.set(l[0], l[1] + 1, l[2], "heavy_weighted_pressure_plate");
            keep(l[0], l[2]);
        }
    }

    /** The block of the plan at a place, or null for air. */
    public String at(int x, int y, int z) {
        return c.at(x, y, z);
    }

    public int count() {
        return c.count();
    }

    // ---- land

    private static double smooth(double from, double to, double v) {
        double t = Math.max(0, Math.min(1, (v - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    /** Distance from the middle of the valley. */
    private static double far(double x, double z) {
        return Math.hypot(x, z + 14) + (HubCanvas.noise(x / 19 + 9, z / 19) - 0.5) * 12;
    }

    private static double river(double x) {
        return 41 + 4.5 * Math.sin(x / 17) + 2 * Math.sin(x / 7.5 + 1) - 1.7;
    }

    /** How far a place is from the water, below 0 in it. */
    private static double shore(double x, double z) {
        double lake = Math.hypot((x - LAKE_X) / 1.25, z - LAKE_Z) - 12 + (HubCanvas.noise(x / 5, z / 5) - 0.5) * 4;
        double pool = Math.hypot(x - RIVER_FROM - 5, z - river(x)) - 6.5;
        double stream = x < RIVER_FROM + 4 || x > LAKE_X ? 99 : Math.abs(z - river(x)) - 3.1 - (HubCanvas.noise(x / 6 + 30, 3) - 0.5) * 1.6;
        return Math.min(Math.min(lake, pool), stream);
    }

    private void shape() {
        for (int x = MIN_X; x <= MAX_X; x++) {
            for (int z = MIN_Z; z <= MAX_Z; z++) {
                double d = far(x, z);
                if (Math.hypot(x, z + 14) > 134) {
                    land[x - MIN_X][z - MIN_Z] = Integer.MIN_VALUE;
                    continue;
                }
                double h = hills(x / 24.0, z / 24.0) * 7 * smooth(42, 72, d) + smooth(66, 122, d) * (8 + hills(x / 30.0 + 60, z / 30.0) * 30);
                h *= 1 - 0.55 * smooth(118, 134, Math.hypot(x, z + 14));
                for (double[] e : EVEN) {
                    double dx = Math.max(Math.max(e[0] - x, x - e[2]), 0);
                    double dz = Math.max(Math.max(e[1] - z, z - e[3]), 0);
                    h = e[4] + (h - e[4]) * smooth(0, e[5], Math.hypot(dx, dz));
                }
                double s = shore(x, z);
                h = h * smooth(1, 13, s);
                if (s < 0) h = -1.6 + Math.max(-2.4, s * 0.8);
                land[x - MIN_X][z - MIN_Z] = (int) Math.round(h);
            }
        }
    }

    /** The land at a place, measured from the village ground. */
    private int height(int x, int z) {
        if (x < MIN_X || x > MAX_X || z < MIN_Z || z > MAX_Z) return Integer.MIN_VALUE;
        return land[x - MIN_X][z - MIN_Z];
    }

    private void keep(int x, int z) {
        if (x >= MIN_X && x <= MAX_X && z >= MIN_Z && z <= MAX_Z) kept[x - MIN_X][z - MIN_Z] = true;
    }

    private boolean isKept(int x, int z) {
        return x < MIN_X || x > MAX_X || z < MIN_Z || z > MAX_Z || kept[x - MIN_X][z - MIN_Z];
    }

    private void ground() {
        for (int x = MIN_X; x <= MAX_X; x++) {
            for (int z = MIN_Z; z <= MAX_Z; z++) {
                int h = height(x, z);
                if (h == Integer.MIN_VALUE) continue;
                int low = h;
                for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) low = Math.min(low, Math.max(h - 14, height(x + s[0], z + s[1])));
                boolean wet = shore(x, z) < 0;
                boolean steep = h - low >= 3;
                double n = hills(x / 9.0 + 5, z / 9.0);
                for (int y = h; y >= low - 3; y--) {
                    String b = y == h ? "grass_block" : y >= h - 2 ? "dirt" : "stone";
                    if (steep || h > 16 && n > 0.63) b = pick(x, y, z, "stone", "stone", "andesite", "cobblestone", "mossy_cobblestone", "tuff");
                    else if (wet) b = pick(x, y, z, "gravel", "sand", "clay", "gravel", "dirt");
                    else if (y == h && n > 0.66) b = pick(x, y, z, "coarse_dirt", "podzol", "grass_block");
                    else if (y == h && far(x, z) > 82 && n < 0.4) b = pick(x, y, z, "podzol", "grass_block", "moss_block");
                    c.set(x, GROUND + y, z, b);
                }
                if (wet) {
                    for (int y = h + 1; y <= -1; y++) c.set(x, GROUND + y, z, "water");
                    keep(x, z);
                }
            }
        }
    }

    // ---- roads

    private static double road(double x, double z) {
        double best = 99;
        for (double[] r : ROADS) {
            double dx = r[2] - r[0];
            double dz = r[3] - r[1];
            double t = Math.max(0, Math.min(1, ((x - r[0]) * dx + (z - r[1]) * dz) / (dx * dx + dz * dz)));
            best = Math.min(best, Math.hypot(x - r[0] - dx * t, z - r[1] - dz * t) - r[4]);
        }
        return best;
    }

    private void roads() {
        for (int x = -90; x <= 90; x++) {
            for (int z = -90; z <= 70; z++) {
                double d = road(x + 0.0, z) + (HubCanvas.noise(x / 2.5, z / 2.5) - 0.5) * 1.3;
                if (d > 0.5 || shore(x, z) < 0) continue;
                int h = height(x, z);
                String b = d > 0 ? pick(x, 60, z, "coarse_dirt", "grass_block", "dirt_path") : HubCanvas.noise(x / 2.2 + 70, z / 2.2) > 0.66
                        ? pick(x, 61, z, "gravel", "cobblestone", "coarse_dirt") : pick(x, 61, z, "dirt_path", "dirt_path", "dirt_path", "dirt_path", "dirt_path", "dirt_path", "packed_mud");
                c.set(x, GROUND + h, z, b);
                if (d > 0) continue;
                keep(x, z);
                boolean step = false;
                for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) step |= height(x + s[0], z + s[1]) == h + 1;
                if (step) {
                    c.set(x, GROUND + h, z, "cobblestone");
                    c.set(x, GROUND + h + 1, z, pick(x, 62, z, "cobblestone_slab", "cobblestone_slab", "mossy_cobblestone_slab"));
                }
            }
        }
    }

    private void square() {
        for (int x = -18; x <= 18; x++) {
            for (int z = -18; z <= 18; z++) {
                double r = Math.hypot(x, z);
                double edge = r + (HubCanvas.noise(x / 3.0 + 11, z / 3.0) - 0.5) * 2.4;
                if (edge > 17) continue;
                keep(x, z);
                String b;
                if (r < 6.6) b = pick(x, 63, z, "grass_block", "moss_block", "podzol", "coarse_dirt", "grass_block");
                else if (r < 7.7) b = "stone_bricks";
                else if (edge > 15.6) b = pick(x, 64, z, "cobblestone", "dirt_path", "gravel", "mossy_cobblestone", "dirt_path");
                else if (r > 11.4 && r < 12.5) b = pick(x, 65, z, "polished_andesite", "polished_andesite", "stone_bricks");
                else b = pick(x, 66, z, "cobblestone", "stone_bricks", "andesite", "gravel", "cobblestone", "mossy_stone_bricks", "stone", "cracked_stone_bricks");
                c.set(x, GROUND, z, b);
                if (r >= 6.6 && r < 7.7) {
                    // A low ring to sit on, open at the four ways.
                    if (Math.min(Math.abs(x), Math.abs(z)) > 1) c.set(x, GROUND + 1, z, Math.floorMod(x + z, 5) == 0 ? "stone_bricks" : "stone_brick_slab");
                } else if (r < 6.6) {
                    double n = chance(x, 67, z);
                    if (n < 0.45) c.set(x, GROUND + 1, z, n < 0.18 ? "fern" : pick(x, 68, z, "poppy", "dandelion", "oxeye_daisy", "cornflower", "azure_bluet"));
                }
            }
        }
        nature.oldOak(0, GROUND, 0);
        HubBuildings.well(c, 11, GROUND, 11);
        HubBuildings.stand(new Frame(c, -11, GROUND, -10, Front.SOUTH), "red", "melon", "pumpkin", "cake");
        HubBuildings.stand(new Frame(c, 11, GROUND, -9, Front.SOUTH), "green", "hay_block", "potted_red_tulip", "pumpkin");
        // A fire with logs around it.
        c.set(-11, GROUND, 11, "cobblestone");
        c.set(-11, GROUND + 1, 11, "campfire[lit=true]");
        for (int i = -1; i <= 1; i++) {
            c.set(-14, GROUND + 1, 11 + i, "stripped_oak_log[axis=z]");
            c.set(-11 + i, GROUND + 1, 14, "stripped_oak_log[axis=x]");
            c.set(-11 + i, GROUND + 1, 8, "stripped_oak_log[axis=x]");
        }
    }

    // ---- work and water

    private void field(int x1, int z1, int x2, int z2, String... crops) {
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                keep(x, z);
                boolean edge = x == x1 || x == x2 || z == z1 || z == z2;
                int row = x - x1;
                for (int y = 1; y <= 6; y++) c.set(x, GROUND + y, z, null);
                c.set(x, GROUND - 1, z, "dirt");
                if (edge) {
                    c.set(x, GROUND, z, pick(x, 70, z, "coarse_dirt", "grass_block", "dirt_path"));
                    boolean gate = z == (z1 + z2) / 2 && (x == x1 || x == x2);
                    if (!gate) c.set(x, GROUND + 1, z, (x == x1 || x == x2) && (z == z1 || z == z2) ? "spruce_log" : "spruce_fence");
                    else c.set(x, GROUND + 1, z, "spruce_fence_gate[facing=east]");
                    if ((x == x1 || x == x2) && (z == z1 || z == z2)) c.set(x, GROUND + 2, z, "lantern");
                } else if (row % 8 == 4) c.set(x, GROUND, z, "water");
                else {
                    String crop = crops[row / 8 % crops.length];
                    boolean fruit = crop.equals("pumpkin") || crop.equals("melon");
                    c.set(x, GROUND, z, "farmland[moisture=7]");
                    if (fruit) {
                        if (chance(x, 71, z) < 0.3) {
                            c.set(x, GROUND, z, "dirt");
                            c.set(x, GROUND + 1, z, crop);
                        } else c.set(x, GROUND + 1, z, crop + "_stem[age=" + (4 + (int) (chance(x, 72, z) * 4)) + "]");
                    } else {
                        int ripe = crop.equals("beetroots") ? 3 : 7;
                        c.set(x, GROUND + 1, z, crop + "[age=" + (chance(x, 73, z) < 0.75 ? ripe : ripe - 1) + "]");
                    }
                }
            }
        }
        scarecrow((x1 + x2) / 2 + 2, (z1 + z2) / 2);
    }

    private void scarecrow(int x, int z) {
        c.set(x, GROUND + 1, z, "spruce_fence");
        c.set(x, GROUND + 2, z, "hay_block[axis=y]");
        c.set(x, GROUND + 2, z - 1, "spruce_fence");
        c.set(x, GROUND + 2, z + 1, "spruce_fence");
        c.set(x, GROUND + 3, z, "carved_pumpkin[facing=" + (x < 0 ? "east" : "west") + "]");
    }

    private void fields() {
        field(44, 11, 68, 23, "wheat");
        field(70, 11, 82, 27, "carrots", "pumpkin");
        field(46, 25, 66, 33, "potatoes", "beetroots", "wheat");
        field(-66, 11, -42, 21, "wheat", "wheat", "melon");
        field(-62, 23, -40, 32, "beetroots", "pumpkin", "carrots");
        // A meadow with a trough, for animals.
        for (int x = -60; x <= -46; x++) {
            for (int z = -10; z <= 3; z++) {
                if (x > -60 && x < -46 && z > -10 && z < 3) continue;
                if (road(x, z) > 0) c.set(x, GROUND + height(x, z) + 1, z, Math.floorMod(x + z, 7) == 0 ? "oak_log" : "oak_fence");
            }
        }
        for (int[] h : new int[][] {{40, 10}, {41, 10}, {41, 11}, {-39, 10}, {-39, 11}, {70, 9}, {48, -3}, {49, -3}, {48, -4}, {66, 0}, {66, 1}, {67, 0}}) {
            int y = GROUND + height(h[0], h[1]) + 1;
            c.set(h[0], y, h[1], "hay_block[axis=" + (chance(h[0], 74, h[1]) < 0.5 ? "x" : "z") + "]");
            if (chance(h[0], 75, h[1]) < 0.4) c.set(h[0], y + 1, h[1], "hay_block[axis=y]");
        }
    }

    private void watermill() {
        int x = 39;
        int bank = (int) Math.round(river(x));
        HubBuildings.house(new Frame(c, x, GROUND, bank - 12, Front.NORTH), HubBuildings.LOOKS[0], null);
        HubBuildings.wheel(c, x, GROUND + 3, bank - 2);
    }

    private void waterfall() {
        int z = (int) Math.round(river(RIVER_FROM + 3));
        int top = Math.max(16, height(RIVER_FROM - 7, z));
        for (int b = -7; b <= 7; b++) {
            for (int a = -12; a <= 2; a++) {
                int x = RIVER_FROM + a;
                double edge = Math.abs(b) / 7.0;
                int h = (int) Math.round(top - 2 - edge * edge * 3 - Math.max(0, a + 3) * (3.4 + chance(a, 76, b)) + chance(x, 77, z + b) * 1.5);
                if (h <= height(x, z + b) && Math.abs(b) > 3) continue;
                for (int y = -3; y <= Math.max(h, -3); y++) c.set(x, GROUND + y, z + b, pick(x, y, z + b, "stone", "stone", "andesite", "cobblestone", "mossy_cobblestone", "tuff"));
                for (int y = Math.max(h, -3) + 1; y <= top + 14; y++) c.set(x, GROUND + y, z + b, null);
                keep(x, z + b);
                land[x - MIN_X][z + b - MIN_Z] = Math.max(h, -3);
            }
        }
        // The water: a short stream on top and then down over every ledge.
        for (int b = -1; b <= 1; b++) {
            for (int a = -10; a <= 3; a++) {
                int x = RIVER_FROM + a;
                int h = height(x, z + b);
                int before = a == -10 ? h : height(x - 1, z + b);
                c.set(x, GROUND + h, z + b, a < -3 ? "water" : "stone");
                for (int y = h + 1; y <= Math.max(before, h + (a < -3 ? 0 : 1)); y++) c.set(x, GROUND + y, z + b, y > h + 1 || a >= -3 ? "water[level=8]" : "water");
            }
        }
    }

    /** A wooden bridge that rises over the river. */
    private void bridge() {
        int middle = (int) Math.round(river(0));
        for (int d = -8; d <= 8; d++) {
            int z = middle + d;
            int far = Math.abs(d);
            int up = far <= 3 ? 2 : far <= 6 ? 1 : 0;
            for (int x = -3; x <= 3; x++) {
                boolean rail = Math.abs(x) == 3;
                for (int y = GROUND + 1; y <= GROUND + 6; y++) c.set(x, y, z, null);
                String way = d < 0 ? "south" : "north";
                keep(x, z);
                if (far == 8 || far == 7) {
                    c.set(x, GROUND, z, "cobblestone");
                    if (far == 7) c.set(x, GROUND + 1, z, rail ? "cobblestone" : "spruce_stairs[facing=" + way + "]");
                    if (far == 7 && rail) c.set(x, GROUND + 2, z, "cobblestone_wall");
                    continue;
                }
                c.set(x, GROUND + up, z, rail ? "dark_oak_log[axis=z]" : far == 4 ? "spruce_planks" : pick(x, 78, z, "spruce_planks", "spruce_planks", "dark_oak_planks"));
                if (far == 4 && !rail) c.set(x, GROUND + 2, z, "spruce_stairs[facing=" + way + "]");
                if (rail) {
                    if (far == 4) c.set(x, GROUND + 2, z, "dark_oak_log[axis=z]");
                    int top = GROUND + (far == 4 ? 3 : up + 1);
                    c.set(x, top, z, "spruce_fence");
                    if (far == 6 || far == 0) c.set(x, top + 1, z, "lantern");
                    if (far == 3) for (int y = GROUND - 4; y < GROUND + 2; y++) c.set(x, y, z, "dark_oak_log");
                }
            }
        }
    }

    /** The terrace in the south where players arrive: figures around them, the parkour before them, a wooden gate behind. */
    private void arrival() {
        int y = GROUND + TERRACE;
        for (int x = -TERRACE_RADIUS; x <= TERRACE_RADIUS; x++) {
            for (int z = ARRIVAL_Z - TERRACE_RADIUS; z <= ARRIVAL_Z + TERRACE_RADIUS; z++) {
                double r = Math.hypot(x, z - ARRIVAL_Z);
                if (r > TERRACE_RADIUS + 0.4) continue;
                keep(x, z);
                for (int h = 1; h <= 12; h++) c.set(x, y + h, z, null);
                boolean edge = r > TERRACE_RADIUS - 0.7;
                c.set(x, y, z, edge ? pick(x, 80, z, "cobblestone", "mossy_cobblestone") : r > 6.4 && r < 7.6 || r < 1.5 ? "polished_andesite"
                        : pick(x, 81, z, "stone_bricks", "stone_bricks", "cobblestone", "andesite", "mossy_stone_bricks"));
                for (int down = y - 1; down >= GROUND - 3; down--) c.set(x, down, z, edge ? pick(x, down, z, "stone_bricks", "cobblestone", "mossy_cobblestone") : "stone");
                // A low wall all around, open towards the village.
                if (edge && (Math.abs(x) > 3 || z > ARRIVAL_Z)) {
                    boolean post = Math.floorMod(x * 3 + z, 7) == 0;
                    c.set(x, y + 1, z, post ? "stone_bricks" : "cobblestone_wall");
                    if (post) c.set(x, y + 2, z, "lantern");
                }
            }
        }
        for (Pad p : pads()) {
            int x = (int) Math.floor(p.x());
            int z = (int) Math.floor(p.z());
            pedestal(x, y, z, p.colour());
        }
        // The figure of the parkour, and a lamp on the other side of its plate.
        pedestal(-3, y, PARKOUR_Z, "light_blue");
        pedestal(3, y, PARKOUR_Z, "light_blue");
        c.set(3, y + 2, PARKOUR_Z, "lantern");
        // The plate of the parkour shines in the middle of it all.
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) c.set(a, y, PARKOUR_Z + b, a == 0 && b == 0 ? "gold_block" : Math.abs(a) + Math.abs(b) == 1 ? "polished_deepslate" : "chiseled_stone_bricks");
        c.set(0, y + 1, PARKOUR_Z, "light_weighted_pressure_plate");
        // Stairs down to the bridge.
        for (int step = 0; step < TERRACE; step++) {
            int z = ARRIVAL_Z - TERRACE_RADIUS - 1 - step;
            for (int x = -4; x <= 4; x++) {
                keep(x, z);
                boolean rail = Math.abs(x) == 4;
                int top = y - step;
                for (int h = GROUND - 2; h < top; h++) c.set(x, h, z, "stone_bricks");
                for (int h = top; h <= y + 8; h++) c.set(x, h, z, null);
                c.set(x, top, z, rail ? "stone_bricks" : "stone_brick_stairs[facing=south]");
                if (rail) c.set(x, top + 1, z, step == 0 || step == TERRACE - 1 ? "stone_bricks" : "cobblestone_wall");
                if (rail && (step == 0 || step == TERRACE - 1)) c.set(x, top + 2, z, "lantern");
            }
        }
        // The gate behind the players, with a roof.
        int back = ARRIVAL_Z + 11;
        for (int x : new int[] {-3, 3}) {
            c.fill(x, y + 1, back, x, y + 6, back, "dark_oak_log");
            c.set(x, y + 1, back - 1, "mossy_cobblestone");
            c.set(x, y + 5, back - 1, "dark_oak_stairs[half=top,facing=south]");
        }
        c.fill(-4, y + 7, back, 4, y + 7, back, "stripped_dark_oak_log[axis=x]");
        for (int x = -5; x <= 5; x++) {
            c.set(x, y + 8, back - 1, "spruce_stairs[facing=south]");
            c.set(x, y + 8, back + 1, "spruce_stairs[facing=north]");
            c.set(x, y + 8, back, "spruce_planks");
            c.set(x, y + 9, back, "spruce_slab");
        }
        for (int x : new int[] {-2, 2}) c.set(x, y + 6, back, "lantern[hanging=true]");
    }

    /** A block a figure stands on, in its colour, with a pale rim in the floor around it. */
    private void pedestal(int x, int floor, int z, String colour) {
        for (int[] s : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) c.set(x + s[0], floor, z + s[1], "smooth_quartz");
        c.set(x, floor + 1, z, colour + "_concrete");
    }

    /** The clearing in the north: a ring of broken pillars. */
    private void ruin() {
        for (int x = -13; x <= 13; x++) {
            for (int z = -13; z <= 13; z++) {
                double r = Math.hypot(x, z) + (HubCanvas.noise(x / 3.0, z / 3.0 + 90) - 0.5) * 1.5;
                if (r > 12.5) continue;
                keep(x, RUIN_Z + z);
                if (r > 9) continue;
                int h = height(x, RUIN_Z + z);
                boolean ring = Math.hypot(x, z) > 4.4 && Math.hypot(x, z) < 5.5;
                c.set(x, GROUND + h, RUIN_Z + z, ring ? "chiseled_stone_bricks" : Math.hypot(x, z) < 1.5 ? "chiseled_stone_bricks" : Math.hypot(x, z) < 2.5 ? "polished_deepslate"
                        : pick(x, 82, z, "stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks", "cobblestone", "mossy_cobblestone", "moss_block"));
            }
        }
        int[] tall = {7, 3, 6, 8, 2, 7, 5, 8};
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 8 + i * Math.PI / 4;
            int x = (int) Math.round(Math.cos(a) * 9.5);
            int z = RUIN_Z + (int) Math.round(Math.sin(a) * 9.5);
            for (int p = 0; p <= 1; p++) for (int q = 0; q <= 1; q++) for (int h = 0; h <= tall[i] - (p + q) % 2 * (i % 2); h++) c.set(x + p, GROUND + h, z + q, pick(x + p, h, z + q, "stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks", "mossy_cobblestone"));
            if (tall[i] >= 5) c.set(x, GROUND + tall[i] + 1, z, "lantern");
        }
    }

    private void lumber() {
        // Where the wood for the village comes from.
        for (int[] p : new int[][] {{-60, -46, 3}, {-60, -42, 2}, {-55, -49, 2}}) {
            for (int row = 0; row < p[2]; row++) {
                for (int i = row; i < p[2] * 2 - row; i++) {
                    for (int k = 0; k < 5; k++) {
                        int y = GROUND + height(p[0] + k, p[1] + i / 2) + 1 + row;
                        if (i % 2 == 0) c.set(p[0] + k, y, p[1] + i / 2, "spruce_log[axis=x]");
                    }
                }
            }
        }
        int y = GROUND + height(-54, -43);
        c.set(-54, y + 1, -43, "stonecutter[facing=south]");
        c.set(-53, y + 1, -42, "oak_log");
        c.set(-55, y + 1, -40, "oak_log[axis=x]");
        c.set(-52, y + 1, -46, "campfire[lit=true]");
    }

    private void lamps() {
        for (int[] p : new int[][] {{-4, 34}, {4, 27}, {-4, 20}, {-4, -21}, {4, -42}, {-4, -50}, {4, -58}, {-4, -66}, {-18, 9}, {18, 3}, {-34, 9}, {-50, 9}, {34, 5}, {50, 5}, {66, 5},
            {-18, -18}, {18, -18}, {-37, -23}, {37, -21}, {-16, 34}, {16, 34}, {-16, 55}, {16, 56}}) {
            if (!isKept(p[0], p[1]) || shore(p[0], p[1]) > 1) lamp(p[0], p[1]);
        }
    }

    private void lamp(int x, int z) {
        int y = GROUND + height(x, z);
        for (int h = 1; h <= 5; h++) if (c.at(x, y + h, z) != null && !c.at(x, y + h, z).contains("slab")) return;
        HubBuildings.lamp(c, x, y, z);
        keep(x, z);
    }

    // ---- green

    /** Room for a tree: nothing but land within {@code r}. */
    private boolean room(int x, int z, int r, int high) {
        int h = height(x, z);
        for (int a = -r; a <= r; a++) {
            for (int b = -r; b <= r; b++) {
                if (isKept(x + a, z + b) || height(x + a, z + b) == Integer.MIN_VALUE) return false;
                for (int y = 1; y <= high; y += 2) {
                    if (h + y <= height(x + a, z + b) || y <= 3 && Math.abs(a) + Math.abs(b) > 2) continue;
                    String there = c.at(x + a, GROUND + h + y, z + b);
                    if (there != null && !there.contains("leaves")) return false;
                }
            }
        }
        return true;
    }

    private void forest() {
        for (int gx = MIN_X; gx <= MAX_X; gx += 4) {
            for (int gz = MIN_Z; gz <= MAX_Z; gz += 4) {
                int x = gx + (int) (chance(gx, 90, gz) * 4);
                int z = gz + (int) (chance(gx, 91, gz) * 4);
                double d = Math.hypot(x, z + 14);
                if (height(x, z) == Integer.MIN_VALUE || d > 131) continue;
                double thick = 0.16 + 0.84 * smooth(56, 76, far(x, z));
                if (d < 34) thick = 0.1;
                // Players see the village when they arrive.
                if (Math.abs(x) < 17 && z > 14 && z < 84) continue;
                if (chance(gx, 92, gz) > thick || !room(x, z, 2, 9)) continue;
                int h = height(x, z);
                int y = GROUND + h;
                // Under the parkour trees stay low.
                double field = Math.hypot(x, z - PARKOUR_Z);
                int most = field < JumpCourse.RADIUS + 5 ? TERRACE + JumpCourse.LOW - 2 - h : 99;
                if (most < 5) {
                    continue;
                }
                double kind = HubCanvas.noise(x / 22.0 + 33, z / 22.0) + (chance(x, 93, z) - 0.5) * 0.35 + (h - 8) * 0.018;
                if (kind > 0.56) nature.spruce(x, y, z, Math.min(most - 2, 9 + (int) (chance(x, 94, z) * 9)));
                else if (most < 16) nature.spruce(x, y, z, Math.min(most - 2, 8));
                else if (kind < 0.27) nature.birch(x, y, z);
                else nature.oak(x, y, z);
            }
        }
        for (int i = 0; i < 260; i++) {
            int x = (int) ((chance(i, 95, 1) - 0.5) * 230);
            int z = (int) ((chance(i, 96, 2) - 0.5) * 230) - 14;
            if (height(x, z) == Integer.MIN_VALUE || !room(x, z, 2, 3) || Math.hypot(x, z - PARKOUR_Z) < 20) continue;
            int y = GROUND + height(x, z);
            if (i % 5 == 0) nature.rock(x, y, z, 1 + chance(i, 97, 3) * 1.4);
            else nature.bush(x, y, z, i % 3 == 0 ? "flowering_azalea" : i % 3 == 1 ? "oak" : "azalea");
        }
    }

    private void plants() {
        String[][] beds = {{"poppy", "red_tulip"}, {"dandelion", "oxeye_daisy"}, {"cornflower", "allium"}, {"azure_bluet", "white_tulip"}, {"oxeye_daisy", "poppy"}};
        for (int x = MIN_X; x <= MAX_X; x++) {
            for (int z = MIN_Z; z <= MAX_Z; z++) {
                int h = height(x, z);
                if (h == Integer.MIN_VALUE) continue;
                int y = GROUND + h;
                String on = c.at(x, y, z);
                if (h == -1 || h == -2) {
                    if ("water".equals(c.at(x, GROUND - 1, z)) && c.at(x, GROUND, z) == null && shore(x, z) > -2.2 && chance(x, 98, z) < 0.12) c.set(x, GROUND, z, "lily_pad");
                }
                if (on == null || c.at(x, y + 1, z) != null || !(on.equals("grass_block") || on.equals("podzol") || on.equals("moss_block"))) continue;
                double n = chance(x, 99, z);
                double bed = HubCanvas.noise(x / 7.0 + 17, z / 7.0);
                boolean woods = far(x, z) > 74;
                String b = null;
                double s = shore(x, z);
                if (s > 0 && s < 1.6 && h == 0 && n < 0.13 && c.at(x, y + 3, z) == null) {
                    for (int k = 1; k <= 1 + (int) (n * 14) % 2; k++) c.set(x, y + k, z, "sugar_cane");
                    continue;
                }
                if (!woods && bed > 0.62 && n < 0.4) b = beds[(int) (HubCanvas.noise(x / 13.0, z / 13.0 + 50) * 0.999 * beds.length)][n < 0.2 ? 0 : 1];
                else if (n < (woods ? 0.16 : 0.2)) b = "fern";
                else if (n > 0.95 && c.at(x, y + 2, z) == null) {
                    String tall = n > 0.985 && !woods ? pick(x, 100, z, "lilac", "rose_bush", "peony") : woods ? "large_fern" : "tall_grass";
                    c.set(x, y + 1, z, tall + "[half=lower]");
                    c.set(x, y + 2, z, tall + "[half=upper]");
                } else if (woods && n > 0.935) b = pick(x, 101, z, "brown_mushroom", "red_mushroom", "sweet_berry_bush[age=1]");
                if (b != null) c.set(x, y + 1, z, b);
            }
        }
    }

    /** Nobody walks out of the valley: unseen blocks stand in the woods on the hills. */
    private void border() {
        for (int x = MIN_X; x <= MAX_X; x++) {
            for (int z = MIN_Z; z <= MAX_Z; z++) {
                double d = Math.hypot(x, z + 14);
                if (d < 126 || d >= 127.5) continue;
                int from = GROUND + height(x, z) + 1;
                for (int y = from; y < from + 9; y++) c.add(x, y, z, "barrier");
            }
        }
    }
}
