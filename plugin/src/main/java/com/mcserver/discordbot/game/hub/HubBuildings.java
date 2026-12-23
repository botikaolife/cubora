package com.mcserver.discordbot.game.hub;

import static com.mcserver.discordbot.game.hub.HubCanvas.chance;
import static com.mcserver.discordbot.game.hub.HubCanvas.pick;

import com.mcserver.discordbot.game.hub.HubCanvas.Frame;

/** The buildings of the hub village: wood, stone and plaster, every house a little different. */
final class HubBuildings {

    /** What a house is made of. {@code across} turns the roof so that its long side looks at the street. */
    record Look(String wood, String plaster, String roof, boolean across, boolean stone) { }

    static final Look[] LOOKS = {
        new Look("spruce", "smooth_sandstone", "dark_oak", false, false),
        new Look("dark_oak", "calcite", "spruce", false, false),
        new Look("spruce", "mud_bricks", "spruce", true, false),
        new Look("dark_oak", "smooth_sandstone", "deepslate_tile", false, true),
        new Look("oak", "stone_bricks", "dark_oak", true, true),
        new Look("spruce", "calcite", "brick", false, false),
        new Look("dark_oak", "packed_mud", "dark_oak", true, false),
    };

    /** How high the roof is above the walls, from the eaves to the ridge. */
    private static final int[] SLOPE = {7, 6, 4, 2, 1, 0};

    private HubBuildings() { }

    private static String planks(String roof) {
        return switch (roof) {
            case "deepslate_tile" -> "deepslate_tiles";
            case "brick" -> "bricks";
            default -> roof + "_planks";
        };
    }

    private static String stone(int x, int y, int z) {
        return y <= 1 ? pick(x, y, z, "cobblestone", "mossy_cobblestone", "cobblestone", "stone", "mossy_stone_bricks") : pick(x, y, z, "cobblestone", "stone_bricks", "stone", "andesite", "stone_bricks", "cobblestone");
    }

    /** One step of a steep roof with a small sweep at the eaves. {@code far} is the distance from the ridge. */
    private static void slope(Frame f, boolean across, int far, int side, int along, int h, String roof) {
        int up = h + SLOPE[far];
        String way = across ? side < 0 ? "{b}" : "{f}" : side < 0 ? "{r}" : "{l}";
        int u = across ? along : side * far;
        int v = across ? 3 + side * far : along;
        if (far == 0) {
            f.set(u, up, v, roof + "_slab");
            f.set(u, up - 1, v, planks(roof));
            return;
        }
        f.set(u, up, v, roof + "_stairs[facing=" + way + "]");
        if (far <= 3) f.set(u, up - 1, v, planks(roof));
        // The underside of the overhang.
        else if (far == 5) f.set(u, up - 1, v, null);
    }

    /**
     * A house of nine by nine with two floors under a steep roof. With a {@code colour} the ground floor is an open
     * stall with an awning, and a figure can stand in it at u 0, v 0. Without one it is somebody's home.
     */
    static void house(Frame f, Look look, String colour) {
        String log = look.wood() + "_log";
        String beam = "stripped_" + look.wood() + "_log";
        boolean stall = colour != null;
        for (int u = -4; u <= 4; u++) {
            for (int v = 0; v <= 7; v++) {
                for (int h = -3; h < 0; h++) f.set(u, h, v, "cobblestone");
                f.set(u, 0, v, u == -4 || u == 4 || v == 7 ? stone(f.x(u, v), 0, f.z(u, v)) : "spruce_planks");
                for (int h = 1; h <= 18; h++) f.set(u, h, v, null);
                boolean wall = Math.abs(u) == 4 || v == 7 || v == 0 && !stall;
                boolean corner = Math.abs(u) == 4 && (v == 0 || v == 7);
                for (int h = 1; h <= 5; h++) if (wall) f.set(u, h, v, corner ? log : stone(f.x(u, v), h, f.z(u, v)));
                f.set(u, 6, v, "spruce_planks");
            }
        }
        // The upper floor reaches one block out over the street.
        for (int u = -4; u <= 4; u++) {
            for (int v = -1; v <= 7; v++) {
                boolean corner = Math.abs(u) == 4 && (v == -1 || v == 7);
                boolean wall = Math.abs(u) == 4 || v == -1 || v == 7;
                if (!wall) continue;
                boolean front = v == -1 || v == 7;
                f.set(u, 6, v, corner ? log : beam + "[axis=" + (front ? "{au}" : "{av}") + "]");
                for (int h = 7; h <= 9; h++) {
                    boolean post = corner || front && Math.abs(u) == 2 || !front && v == 3;
                    f.set(u, h, v, post ? log : look.stone() ? stone(f.x(u, v), h, f.z(u, v)) : look.plaster());
                }
                f.set(u, 10, v, corner ? log : beam + "[axis=" + (front ? "{au}" : "{av}") + "]");
            }
        }
        for (int u : new int[] {-4, 4}) f.set(u, 5, -1, look.wood() + "_stairs[half=top,facing={b}]");
        // Windows: a wide one to the street, small ones to the sides.
        for (int u = -1; u <= 1; u++) for (int h = 8; h <= 9; h++) f.set(u, h, -1, "glass_pane");
        for (int v : new int[] {1, 5}) for (int u : new int[] {-4, 4}) for (int h = 8; h <= 9; h++) f.set(u, h, v, "glass_pane");
        for (int u : new int[] {-2, 2}) f.set(u, 8, -2, look.wood() + "_trapdoor[facing={f},open=true,half=bottom]");
        for (int u : new int[] {-2, 2}) f.set(u, 9, -2, look.wood() + "_trapdoor[facing={f},open=true,half=top]");
        for (int h = 8; h <= 9; h++) f.set(0, h, 7, "glass_pane");
        f.set(0, 9, 3, "lantern[hanging=true]");
        f.set(0, 10, 3, beam + "[axis={au}]");
        roof(f, look);
        if (stall) stall(f, look, colour);
        else home(f, look);
        // A chimney that smokes.
        int side = chance(f.x(), 41, f.z()) < 0.5 ? -3 : 3;
        for (int h = 11; h <= 18; h++) f.set(side, h, 5, h == 18 ? "campfire[lit=true]" : pick(f.x() + h, h, f.z(), "bricks", "bricks", "cobblestone", "granite"));
    }

    private static void roof(Frame f, Look look) {
        String wall = look.stone() ? "stone_bricks" : look.plaster();
        int from = look.across() ? -5 : -2;
        int to = look.across() ? 5 : 8;
        // The two gables under the roof.
        for (int far = 0; far <= 3; far++) {
            for (int side : new int[] {-1, 1}) {
                for (int end : look.across() ? new int[] {-4, 4} : new int[] {-1, 7}) {
                    for (int h = 11; h < 10 + SLOPE[far]; h++) {
                        String b = far == 0 && h <= 15 && h >= 13 ? look.wood() + "_log" : wall;
                        if (look.across()) f.set(end, h, 3 + side * far, b);
                        else f.set(side * far, h, end, b);
                    }
                }
            }
        }
        for (int along = from; along <= to; along++) for (int far = 0; far <= 5; far++) for (int side : new int[] {-1, 1}) slope(f, look.across(), far, side, along, 10, look.roof());
        if (look.across()) {
            // A dormer breaks the long slope.
            for (int v = -1; v <= 1; v++) {
                for (int u = -2; u <= 2; u++) {
                    for (int h = 11; h <= 13; h++) {
                        if (v == -1) f.set(u, h, v, Math.abs(u) == 2 ? look.wood() + "_log" : u == 0 && h < 13 ? "glass_pane" : wall);
                        else if (Math.abs(u) == 2) f.set(u, h, v, wall);
                    }
                }
            }
            f.set(0, 14, -1, wall);
            for (int v = -2; v <= 2; v++) {
                for (int side : new int[] {-1, 1}) {
                    f.set(side * 3, 13, v, look.roof() + "_stairs[facing=" + (side < 0 ? "{r}" : "{l}") + "]");
                    f.set(side * 2, 14, v, look.roof() + "_stairs[facing=" + (side < 0 ? "{r}" : "{l}") + "]");
                    f.set(side, 15, v, look.roof() + "_stairs[facing=" + (side < 0 ? "{r}" : "{l}") + "]");
                    if (v > -2) f.set(side, 14, v, planks(look.roof()));
                }
                f.set(0, 16, v, look.roof() + "_slab");
                f.set(0, 15, v, planks(look.roof()));
            }
        } else {
            for (int h = 12; h <= 13; h++) f.set(0, h, -1, "glass_pane");
            f.set(0, 16, -2, look.wood() + "_fence");
        }
    }

    private static void stall(Frame f, Look look, String colour) {
        // A back room behind a wall with goods, so the stall is not a black hole.
        for (int u = -3; u <= 3; u++) {
            for (int h = 1; h <= 5; h++) {
                String b = look.wood() + "_planks";
                if (Math.abs(u) == 3) b = look.wood() + "_log";
                else if (Math.abs(u) == 2 && h <= 3) b = pick(f.x() + u, h, f.z(), "bookshelf", "barrel[facing={f}]", "barrel[facing={f}]", "bookshelf");
                else if (Math.abs(u) <= 1 && h >= 2 && h <= 4) b = colour + "_terracotta";
                f.set(u, h, 4, b);
            }
        }
        f.set(-3, 5, 0, look.wood() + "_stairs[half=top,facing={l}]");
        f.set(3, 5, 0, look.wood() + "_stairs[half=top,facing={r}]");
        for (int u : new int[] {-2, 2}) f.set(u, 5, 2, "lantern[hanging=true]");
        for (int u = -2; u <= 2; u++) for (int v = -3; v < 0; v++) f.set(u, 0, v, pick(f.x(u, v), 43, f.z(u, v), "cobblestone", "stone_bricks", "cobblestone", "gravel", "andesite"));
        f.set(-3, 1, 1, "barrel[facing=up]");
        f.set(-3, 1, 2, "barrel[facing={r}]");
        f.set(-3, 2, 2, "potted_" + pick(f.x(), 42, f.z(), "poppy", "dandelion", "cornflower", "red_tulip"));
        f.set(3, 1, 1, "composter[level=8]");
        f.set(3, 1, 2, "hay_block[axis=y]");
        f.set(3, 2, 2, "hay_block[axis={au}]");
        // The figure's place: a low step at the front.
        f.set(0, 1, 1, "spruce_slab");
        // The awning.
        for (int u = -4; u <= 4; u++) {
            String cloth = Math.floorMod(u, 2) == 0 ? colour : "white";
            f.set(u, 6, -2, cloth + "_wool");
            if (Math.abs(u) <= 1) f.set(u, 7, -2, "flowering_azalea_leaves[persistent=true]");
        }
        for (int u : new int[] {-4, 4}) {
            f.set(u, 4, -1, colour + "_wall_banner[facing={f}]");
            f.set(u, 1, -1, "stone_brick_wall");
            f.set(u, 2, -1, "potted_flowering_azalea_bush");
        }
    }

    private static void home(Frame f, Look look) {
        f.set(0, 1, 0, look.wood() + "_door[facing={b},half=lower]");
        f.set(0, 2, 0, look.wood() + "_door[facing={b},half=upper]");
        f.set(0, 0, -1, "cobblestone");
        for (int u : new int[] {-2, 2}) {
            f.set(u, 2, 0, "glass_pane");
            f.set(u, 3, 0, "glass_pane");
            f.set(u, 1, -1, "flowering_azalea_leaves[persistent=true]");
        }
        for (int v : new int[] {2, 5}) for (int u : new int[] {-4, 4}) for (int h = 2; h <= 3; h++) f.set(u, h, v, "glass_pane");
        for (int u : new int[] {-1, 1}) f.set(u, 5, -1, "lantern[hanging=true]");
        f.set(0, 5, 3, "lantern[hanging=true]");
        f.set(-3, 1, 6, "crafting_table");
        f.set(-2, 1, 6, "furnace[facing={f}]");
        f.set(3, 1, 6, "bookshelf");
        f.set(3, 2, 6, "bookshelf");
        f.set(5, 1, 3, "barrel[facing=up]");
        f.set(5, 1, 4, "barrel[facing={r}]");
        for (int v = 4; v <= 6; v++) f.set(-5, 1, v, look.wood() + "_log[axis={av}]");
        f.set(-5, 2, 5, look.wood() + "_log[axis={av}]");
    }

    /** The clock tower over the north road. The road runs through it. */
    static void clockTower(HubCanvas c, int cx, int y, int cz) {
        for (int a = -5; a <= 5; a++) {
            for (int b = -5; b <= 5; b++) {
                boolean edge = Math.abs(a) == 5 || Math.abs(b) == 5;
                boolean corner = Math.abs(a) >= 4 && Math.abs(b) >= 4;
                for (int h = -3; h <= 48; h++) if (h >= 1 || h < 0) c.set(cx + a, y + h, cz + b, h < 0 ? "cobblestone" : null);
                if (edge && !(Math.abs(a) == 5 && Math.abs(b) == 5)) for (int h = 1; h <= 8; h++) c.set(cx + a, y + h, cz + b, stone(cx + a, h, cz + b));
                if (Math.abs(a) == 5 && Math.abs(b) == 5) for (int h = 1; h <= 4; h++) c.set(cx + a, y + h, cz + b, h == 4 ? "cobblestone_slab" : stone(cx + a, h, cz + b));
                if (Math.abs(a) > 4 || Math.abs(b) > 4) continue;
                boolean wall = Math.abs(a) == 4 || Math.abs(b) == 4;
                c.set(cx + a, y + 8, cz + b, "spruce_planks");
                for (int h = 1; h <= 7; h++) if (Math.abs(a) >= 3 || wall) c.set(cx + a, y + h, cz + b, stone(cx + a, h, cz + b));
                for (int h = 9; h <= 28; h++) if (wall) c.set(cx + a, y + h, cz + b, corner ? h % 6 == 3 ? "stone_bricks" : "cobblestone" : stone(cx + a, h, cz + b));
                if (wall) {
                    c.set(cx + a, y + 18, cz + b, corner ? "spruce_log" : "stripped_spruce_log[axis=" + (Math.abs(b) == 4 ? "x" : "z") + "]");
                    for (int h = 29; h <= 33; h++) if (corner || h == 33 || h == 29) c.set(cx + a, y + h, cz + b, corner ? "spruce_log" : h == 29 ? "stripped_spruce_log[axis=" + (Math.abs(b) == 4 ? "x" : "z") + "]" : "spruce_planks");
                        else if (h == 30) c.set(cx + a, y + h, cz + b, "spruce_fence");
                }
                c.set(cx + a, y + 29, cz + b, wall ? c.at(cx + a, y + 29, cz + b) : "spruce_planks");
            }
        }
        // The passage, as an arch.
        for (int b = -5; b <= 5; b++) {
            for (int a = -2; a <= 2; a++) for (int h = 1; h <= 6; h++) c.set(cx + a, y + h, cz + b, h == 6 && Math.abs(a) == 2 ? "stone_brick_stairs[half=top,facing=" + (a < 0 ? "west" : "east") + "]" : null);
            for (int a : new int[] {-3, 3}) if (Math.floorMod(b, 5) == 0) for (int h = 1; h <= 7; h++) c.set(cx + a, y + h, cz + b, "spruce_log");
        }
        for (int b : new int[] {-3, 3}) c.set(cx, y + 6, cz + b, "lantern[hanging=true]");
        // The lower roof around the tower.
        for (int a = -6; a <= 6; a++) {
            for (int b = -6; b <= 6; b++) {
                int far = Math.max(Math.abs(a), Math.abs(b));
                if (far < 5) continue;
                boolean ns = Math.abs(b) == far;
                String way = ns ? b < 0 ? "south" : "north" : a < 0 ? "east" : "west";
                c.set(cx + a, y + 14 - far, cz + b, "dark_oak_stairs[facing=" + way + "]");
            }
        }
        // Four clocks.
        for (int i = 0; i < 4; i++) {
            for (int a = -3; a <= 3; a++) {
                for (int h = -3; h <= 3; h++) {
                    double r = Math.hypot(a, h);
                    if (r > 3.7) continue;
                    boolean hand = a == 0 && h >= 0 && h <= 2 || h == 0 && a == 1;
                    String b = r > 2.9 ? "stripped_dark_oak_wood" : hand ? "dark_oak_wood" : r == 2 ? "smooth_sandstone" : "calcite";
                    int out = 5;
                    c.set(cx + (i == 0 ? a : i == 1 ? -a : i == 2 ? out : -out), y + 24 + h, cz + (i == 0 ? out : i == 1 ? -out : a * (i == 2 ? -1 : 1)), b);
                }
            }
        }
        c.set(cx, y + 32, cz, "bell[attachment=ceiling]");
        c.fill(cx - 4, y + 33, cz, cx + 4, y + 33, cz, "stripped_spruce_log[axis=x]");
        for (int a : new int[] {-3, 3}) for (int b : new int[] {-3, 3}) c.set(cx + a, y + 32, cz + b, "lantern[hanging=true]");
        // The spire: a wide brim, then steep.
        int[] high = {50, 46, 42, 39, 36, 34, 33};
        for (int a = -6; a <= 6; a++) {
            for (int b = -6; b <= 6; b++) {
                int far = Math.max(Math.abs(a), Math.abs(b));
                boolean ns = Math.abs(b) == far;
                String way = ns ? b < 0 ? "south" : "north" : a < 0 ? "east" : "west";
                int bottom = far == 6 ? 33 : far == 5 ? 34 : high[far + 1] + 1;
                for (int h = bottom; h < high[far]; h++) c.set(cx + a, y + h, cz + b, chance(cx + a, h, cz + b) < 0.2 ? "spruce_planks" : "dark_oak_planks");
                c.set(cx + a, y + high[far], cz + b, far == 0 ? "dark_oak_planks" : "dark_oak_stairs[facing=" + way + "]");
            }
        }
        c.fill(cx, y + 51, cz, cx, y + 52, cz, "dark_oak_fence");
        c.set(cx, y + 53, cz, "lightning_rod");
    }

    /** A windmill; its sails look west or, with {@code turned}, south. */
    static void windmill(HubCanvas c, int cx, int y, int cz) {
        for (int h = -4; h <= 17; h++) {
            double r = h < 6 ? 5.3 : 5.3 - (h - 5) * 0.12;
            for (int a = -6; a <= 6; a++) {
                for (int b = -6; b <= 6; b++) {
                    double d = Math.hypot(a, b);
                    if (d > r) continue;
                    boolean skin = d > r - 1.1;
                    String s = h <= 5 ? stone(cx + a, h, cz + b) : h == 6 || h == 12 ? "spruce_planks" : "calcite";
                    if (h > 6 && Math.min(Math.abs(a), Math.abs(b)) <= 0 && h != 12) s = "stripped_spruce_log";
                    c.set(cx + a, y + h, cz + b, h < 1 ? h == 0 ? "spruce_planks" : "cobblestone" : skin || h == 6 || h == 12 ? s : null);
                }
            }
        }
        for (int i = 0; i < 6; i++) {
            double r = 5.6 - i * 1.05;
            for (int a = -6; a <= 6; a++) for (int b = -6; b <= 6; b++) if (Math.hypot(a, b) <= r) for (int k = 0; k < 2; k++) if (i > 0 || k > 0) c.set(cx + a, y + 17 + i * 2 + k - 1, cz + b, chance(a, i, b) < 0.25 ? "spruce_planks" : "dark_oak_planks");
        }
        c.set(cx - 5, y + 1, cz, "spruce_door[facing=east,half=lower]");
        c.set(cx - 5, y + 2, cz, "spruce_door[facing=east,half=upper]");
        c.set(cx - 5, y + 0, cz, "cobblestone");
        for (int h : new int[] {8, 9}) for (int[] w : new int[][] {{0, 5}, {0, -5}, {5, 0}}) c.set(cx + w[0], y + h, cz + w[1], "glass_pane");
        // Sails.
        int hub = y + 15;
        int x = cx - 7;
        c.fill(cx - 7, hub, cz, cx - 3, hub, cz, "dark_oak_log[axis=x]");
        for (int i = 1; i <= 11; i++) {
            int[][] arms = {{i, 0, 0, 1}, {-i, 0, 0, -1}, {0, i, -1, 0}, {0, -i, 1, 0}};
            for (int[] m : arms) {
                c.set(x, hub + m[0], cz + m[1], m[0] == 0 ? "stripped_spruce_log[axis=z]" : "stripped_spruce_log[axis=y]");
                if (i < 3) continue;
                for (int k = 1; k <= 3; k++) c.set(x, hub + m[0] + m[2] * k, cz + m[1] + m[3] * k, k == 3 || i == 3 || i == 11 ? "spruce_fence" : "white_wool");
            }
        }
    }

    /** A big barn with a double door, open to the front. */
    static void barn(Frame f) {
        int[] roof = {9, 9, 8, 7, 5, 3, 2};
        for (int v = 0; v <= 12; v++) {
            for (int u = -6; u <= 6; u++) {
                int far = Math.abs(u);
                boolean wall = far == 6 || v == 0 || v == 12;
                boolean post = far == 6 && v % 4 == 0 || (v == 0 || v == 12) && far % 3 == 0;
                for (int h = -2; h <= 0; h++) f.set(u, h, v, h == 0 && !wall ? pick(u, 50, v, "coarse_dirt", "dirt_path", "hay_block") : "cobblestone");
                for (int h = 1; h <= 16; h++) f.set(u, h, v, null);
                int top = 5 + roof[far];
                for (int h = 1; h < top; h++) {
                    if (!wall || far == 6 && h > 6) continue;
                    f.set(u, h, v, h == 1 ? stone(u, h, v) : post ? "dark_oak_log" : h == 7 ? "stripped_dark_oak_log[axis={au}]" : "mangrove_planks");
                }
            }
        }
        for (int v = -1; v <= 13; v++) {
            for (int far = 0; far <= 7; far++) {
                int top = far == 7 ? 6 : 5 + roof[far];
                for (int s : new int[] {-1, 1}) {
                    if (far == 0) f.set(0, top + 1, v, "dark_oak_slab");
                    if (far <= 1) {
                        f.set(s * far, top, v, "dark_oak_planks");
                        continue;
                    }
                    f.set(s * far, top, v, "dark_oak_stairs[facing=" + (s < 0 ? "{r}" : "{l}") + "]");
                    for (int h = 5 + (far < 7 ? roof[Math.min(6, far + 1)] : 2) + 1; h < top; h++) f.set(s * far, h, v, "dark_oak_planks");
                }
            }
        }
        for (int u = -2; u <= 2; u++) for (int h = 1; h <= 5; h++) f.set(u, h, 0, h == 5 && Math.abs(u) == 2 ? "dark_oak_stairs[half=top,facing=" + (u < 0 ? "{l}" : "{r}") + "]" : null);
        for (int u = -1; u <= 1; u++) for (int h = 9; h <= 11; h++) f.set(u, h, 0, u == 0 || h == 10 ? "stripped_oak_log[axis=y]" : "hay_block[axis={av}]");
        for (int v = 2; v <= 10; v++) {
            for (int s : new int[] {-1, 1}) {
                if (v % 4 == 0) f.set(s * 3, 6, v, "lantern[hanging=true]");
                for (int h = 1; h <= 1 + (int) (chance(v, 51, s) * 4); h++) f.set(s * 5, h, v, "hay_block[axis={av}]");
                if (chance(v, 52, s) < 0.6) f.set(s * 4, 1, v, "hay_block[axis={au}]");
            }
            if (v % 4 == 0) for (int u = -5; u <= 5; u++) f.set(u, 7, v, "stripped_dark_oak_log[axis={au}]");
        }
    }

    /** Four posts with a small roof over a round of water. */
    static void well(HubCanvas c, int x, int y, int z) {
        for (int a = -2; a <= 2; a++) {
            for (int b = -2; b <= 2; b++) {
                boolean edge = Math.abs(a) == 2 || Math.abs(b) == 2;
                if (Math.abs(a) == 2 && Math.abs(b) == 2) {
                    c.set(x + a, y + 1, z + b, "cobblestone_wall");
                    continue;
                }
                c.set(x + a, y, z + b, edge ? "cobblestone" : "water");
                c.set(x + a, y - 1, z + b, edge ? "cobblestone" : "water");
                c.set(x + a, y - 2, z + b, "cobblestone");
                if (edge) c.set(x + a, y + 1, z + b, pick(x + a, y, z + b, "stone_bricks", "cobblestone", "mossy_cobblestone"));
            }
        }
        for (int a : new int[] {-2, 2}) for (int b : new int[] {-2, 2}) c.fill(x + a, y + 2, z + b, x + a, y + 4, z + b, "spruce_fence");
        for (int i = 0; i <= 3; i++) {
            int r = 3 - i;
            for (int a = -r; a <= r; a++) {
                for (int b = -r; b <= r; b++) {
                    int far = Math.max(Math.abs(a), Math.abs(b));
                    if (far < r - 1) continue;
                    c.set(x + a, y + 5 + i, z + b, r == 0 ? "spruce_slab" : far < r ? "spruce_planks" : "spruce_stairs[facing=" + (Math.abs(b) == r ? b < 0 ? "south" : "north" : a < 0 ? "east" : "west") + "]");
                }
            }
        }
        c.set(x, y + 5, z, "spruce_planks");
        c.set(x, y + 4, z, "lantern[hanging=true]");
    }

    /** A small cart or stand with a cloth roof. */
    static void stand(Frame f, String colour, String... goods) {
        for (int u = -2; u <= 2; u++) {
            f.set(u, 1, 0, Math.abs(u) == 2 ? "spruce_fence" : "barrel[facing={f}]");
            if (Math.abs(u) < 2) f.set(u, 2, 0, goods[(u + 1) % goods.length]);
            for (int v = -1; v <= 2; v++) f.set(u, 4, v, (Math.floorMod(u, 2) == 0 ? colour : "white") + (v == -1 || v == 2 ? "_carpet" : "_wool"));
        }
        for (int u : new int[] {-2, 2}) for (int v : new int[] {0, 2}) for (int h = 1; h <= 3; h++) f.set(u, h, v, "spruce_fence");
        f.set(0, 3, 1, "lantern[hanging=true]");
        f.set(1, 1, 2, "hay_block[axis=y]");
    }

    static void lamp(HubCanvas c, int x, int y, int z) {
        c.set(x, y + 1, z, "cobblestone_wall");
        c.set(x, y + 2, z, "spruce_fence");
        c.set(x, y + 3, z, "spruce_fence");
        c.set(x, y + 4, z, "lantern");
    }

    /** The wheel of the watermill, standing across x. */
    static void wheel(HubCanvas c, int cx, int cy, int z) {
        for (int a = -5; a <= 5; a++) {
            for (int b = -5; b <= 5; b++) {
                double r = Math.hypot(a, b);
                if (r > 5.3) continue;
                boolean spoke = a == 0 || b == 0 || Math.abs(a) == Math.abs(b);
                if (r > 4.2) c.set(cx + a, cy + b, z, "spruce_planks");
                else if (r < 1) c.fill(cx, cy, z - 2, cx, cy, z + 1, "dark_oak_log[axis=z]");
                else if (spoke) c.set(cx + a, cy + b, z, "stripped_spruce_wood");
                if (r > 4.7 && (a + b & 1) == 0) c.set(cx + a, cy + b, z + 1, "spruce_trapdoor[open=true,facing=south]");
            }
        }
    }
}
