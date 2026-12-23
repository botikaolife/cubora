package com.mcserver.discordbot.game.hub;

import static com.mcserver.discordbot.game.hub.HubCanvas.chance;
import static com.mcserver.discordbot.game.hub.HubCanvas.pick;

/** Trees and rocks for the hub. {@code y} is always the block they stand on. */
final class HubNature {

    private final HubCanvas c;

    HubNature(HubCanvas canvas) {
        c = canvas;
    }

    private void leaf(int x, int y, int z, String kind) {
        c.add(x, y, z, kind + "_leaves[persistent=true]");
    }

    /** A cloud of leaves with a rough skin. */
    private void crown(double x, double y, double z, double wide, double high, String... kinds) {
        for (int a = (int) Math.floor(x - wide - 1); a <= x + wide + 1; a++) {
            for (int b = (int) Math.floor(y - high - 1); b <= y + high + 1; b++) {
                for (int d = (int) Math.floor(z - wide - 1); d <= z + wide + 1; d++) {
                    double dy = (b - y) / (b < y ? high * 0.65 : high);
                    double r = Math.sqrt((a - x) * (a - x) / (wide * wide) + dy * dy + (d - z) * (d - z) / (wide * wide));
                    if (r < 0.86 + chance(a, b, d) * 0.24) leaf(a, b, d, kinds[(int) (HubCanvas.noise(a / 2.5 + b, d / 2.5) * 0.999 * kinds.length)]);
                }
            }
        }
    }

    /** A thick line of wood that gets thinner. */
    private void limb(double x1, double y1, double z1, double x2, double y2, double z2, double r1, double r2, String wood) {
        int steps = (int) (Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1) + (z2 - z1) * (z2 - z1)) * 2) + 1;
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            double x = x1 + (x2 - x1) * t;
            double y = y1 + (y2 - y1) * t;
            double z = z1 + (z2 - z1) * t;
            double r = r1 + (r2 - r1) * t;
            int n = (int) Math.ceil(r);
            for (int a = -n; a <= n; a++) {
                for (int b = -n; b <= n; b++) {
                    for (int d = -n; d <= n; d++) {
                        if (a * a + b * b + d * d <= r * r + 0.2) c.set((int) Math.round(x) + a, (int) Math.round(y) + b, (int) Math.round(z) + d, wood);
                    }
                }
            }
        }
    }

    void oak(int x, int y, int z) {
        int tall = 5 + (int) (chance(x, 21, z) * 4);
        c.fill(x, y + 1, z, x, y + tall + 1, z, "oak_log");
        double lean = chance(x, 22, z) * Math.PI * 2;
        double wide = 2.7 + chance(x, 23, z) * 1.1;
        crown(x, y + tall + 1, z, wide, 2.6, "oak");
        crown(x + Math.cos(lean) * 2, y + tall - 0.5, z + Math.sin(lean) * 2, wide * 0.72, 1.8, "oak");
        crown(x - Math.cos(lean) * 1.8, y + tall + 0.4, z - Math.sin(lean) * 1.8, wide * 0.7, 1.7, "oak");
    }

    void birch(int x, int y, int z) {
        int tall = 8 + (int) (chance(x, 24, z) * 4);
        c.fill(x, y + 1, z, x, y + tall, z, "birch_log");
        crown(x, y + tall - 1.5, z, 2.1, 4.2, "birch");
    }

    void spruce(int x, int y, int z, int tall) {
        c.fill(x, y + 1, z, x, y + tall - 3, z, "spruce_log");
        double most = 1.6 + tall * 0.13;
        for (int h = 3; h <= tall + 1; h++) {
            double t = (tall + 1 - h) / (double) (tall - 2);
            // Every third ring is wide and the ones above it draw in.
            double r = most * t * (1 - Math.floorMod(tall - h, 3) * 0.17) + 0.35;
            int n = (int) Math.ceil(r);
            for (int a = -n; a <= n; a++) for (int d = -n; d <= n; d++) if (Math.hypot(a, d) <= r + chance(x + a, h, z + d) * 0.35) leaf(x + a, y + h, z + d, "spruce");
        }
    }

    void bush(int x, int y, int z, String kind) {
        leaf(x, y + 1, z, kind);
        for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (chance(x + s[0], 25, z + s[1]) < 0.6 && c.at(x + s[0], y, z + s[1]) != null) leaf(x + s[0], y + 1, z + s[1], kind);
        if (chance(x, 26, z) < 0.4) leaf(x, y + 2, z, kind);
    }

    void rock(int x, int y, int z, double r) {
        int n = (int) Math.ceil(r);
        for (int a = -n; a <= n; a++) {
            for (int b = -1; b <= n; b++) {
                for (int d = -n; d <= n; d++) {
                    if (a * a + b * b * 1.5 + d * d <= r * r * (0.75 + chance(x + a, y + b, z + d) * 0.4)) {
                        c.set(x + a, y + 1 + b, z + d, pick(x + a, b, z + d, "stone", "stone", "andesite", "cobblestone", "mossy_cobblestone"));
                    }
                }
            }
        }
    }

    /** The old oak in the middle of the village: roots, a trunk that splits, and seven crowns with lanterns under them. */
    void oldOak(int x, int y, int z) {
        String wood = "oak_wood";
        limb(x, y, z, x + 0.6, y + 8, z - 0.4, 2.3, 1.7, wood);
        limb(x + 0.6, y + 8, z - 0.4, x - 0.5, y + 22, z + 0.5, 1.7, 0.9, wood);
        for (int i = 0; i < 7; i++) {
            double a = i * Math.PI * 2 / 7 + 0.4 + (chance(i, 27, 1) - 0.5) * 0.4;
            double far = 4.4 + chance(i, 28, 1) * 1.6;
            limb(x + Math.cos(a) * 1.4, y + 2.4, z + Math.sin(a) * 1.4, x + Math.cos(a) * far, y + 0.2, z + Math.sin(a) * far, 0.9, 0.4, wood);
        }
        // Each arm: direction, reach, how high it ends and where it leaves the trunk.
        double[][] arms = {{0.3, 11, 15, 8}, {1.35, 11, 18, 12}, {2.3, 11.5, 14.5, 9}, {3.25, 11, 17, 11}, {4.2, 11, 14.5, 8}, {5.2, 11.5, 18, 13}};
        for (double[] m : arms) {
            double tx = x + Math.cos(m[0]) * m[1];
            double tz = z + Math.sin(m[0]) * m[1];
            double mx = x + Math.cos(m[0] + 0.2) * m[1] * 0.55;
            double mz = z + Math.sin(m[0] + 0.2) * m[1] * 0.55;
            limb(x + 0.4, y + m[3], z, mx, y + m[3] + 3.4, mz, 0.95, 0.7, wood);
            limb(mx, y + m[3] + 3.4, mz, tx, y + m[2], tz, 0.7, 0.3, wood);
            crown(tx, y + m[2] + 1.5, tz, 6.6, 4, "oak", "oak", "oak", "azalea");
            crown(mx + (tz - z) * 0.4, y + m[2] + 3.4, mz - (tx - x) * 0.4, 5.6, 4, "oak");
        }
        crown(x, y + 24, z, 8.5, 5.4, "oak", "oak", "azalea");
        // Lanterns on the undersides of the crowns, high enough to walk under.
        for (int a = -17; a <= 17; a++) {
            for (int d = -17; d <= 17; d++) {
                if (Math.floorMod(a, 4) != 1 || Math.floorMod(d + (a >> 2) * 2, 4) != 1 || Math.hypot(a, d) < 4 || chance(a, 29, d) < 0.35) continue;
                for (int h = 8; h <= 20; h++) {
                    String b = c.at(x + a, y + h, z + d);
                    if (b == null) continue;
                    if (!b.contains("leaves")) break;
                    int down = 1 + (int) (chance(a, 30, d) * 3);
                    for (int i = 1; i < down; i++) c.set(x + a, y + h - i, z + d, "oak_fence");
                    c.set(x + a, y + h - down, z + d, "lantern[hanging=true]");
                    break;
                }
            }
        }
    }
}
