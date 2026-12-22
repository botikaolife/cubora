package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.game.SavedLocation;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * A simple ready-made arena for {@code /arena build}, so a server can play without building first. Parkour and
 * hide-and-seek need a map of their own. Pure: it only says which block goes where.
 */
public final class Blueprint {

    private static final int RADIUS = 12;
    private static final int WALL = 5;
    /** Heights of the breakable layers above the bottom. */
    private static final int[] LAYERS = {6, 11, 16};

    private final GameKind game;
    private final int x;
    private final int y;
    private final int z;

    /** @param x middle of the arena; {@code y} is its bottom layer */
    public Blueprint(GameKind game, int x, int y, int z) {
        this.game = game;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static boolean has(GameKind game) {
        return game.fights() || game == GameKind.SUMO || game.breaksFloor();
    }

    public static int height(GameKind game) {
        return game.breaksFloor() ? LAYERS[LAYERS.length - 1] + 6 : game == GameKind.SUMO ? 13 : WALL + 3;
    }

    public Region region() {
        return new Region(x - RADIUS, y, z - RADIUS, x + RADIUS, y + height(game) - 1, z + RADIUS);
    }

    private String floorMaterial() {
        return game == GameKind.SPLEEF ? "SNOW_BLOCK" : "SMOOTH_SANDSTONE";
    }

    /** The material at a place of {@link #region()}; AIR where nothing is built. */
    public String at(int bx, int by, int bz) {
        int dx = Math.abs(bx - x);
        int dz = Math.abs(bz - z);
        int up = by - y;
        if (dx == RADIUS || dz == RADIUS) return game.fights() && up > WALL ? "AIR" : up == 0 ? "STONE_BRICKS" : "GLASS";
        if (up == 0) return game.fights() ? "STONE_BRICKS" : "BLACK_CONCRETE";
        if (game.fights()) return up == 1 && dx == RADIUS - 1 && dz == RADIUS - 1 ? "SEA_LANTERN" : "AIR";
        if (game == GameKind.SUMO) return up == 7 && dx * dx + dz * dz <= 30 ? (dx == 0 && dz == 0 ? "SEA_LANTERN" : "SMOOTH_STONE") : "AIR";
        return isFloor(up) ? floorMaterial() : "AIR";
    }

    private static boolean isFloor(int up) {
        for (int l : LAYERS) if (l == up) return true;
        return false;
    }

    /** Fills in everything a match needs. */
    public void setUp(Arena a, String world) {
        Region r = region();
        a.world = world;
        a.cornerA = new int[] {r.x1(), r.y1(), r.z1()};
        a.cornerB = new int[] {r.x2(), r.y2(), r.z2()};
        int standing = game.fights() ? 1 : game == GameKind.SUMO ? 8 : LAYERS[LAYERS.length - 1] + 1;
        double ring = game == GameKind.SUMO ? 3.5 : RADIUS - 4;
        int spots = game == GameKind.DUEL ? 2 : 8;
        a.spawns.clear();
        List<SavedLocation> ringed = new ArrayList<>();
        for (int i = 0; i < spots; i++) {
            double angle = 2 * Math.PI * i / spots;
            double sx = Math.cos(angle) * ring;
            double sz = Math.sin(angle) * ring;
            // Facing the middle.
            float yaw = (float) Math.toDegrees(Math.atan2(sx, -sz));
            ringed.add(new SavedLocation(world, x + 0.5 + sx, y + standing, z + 0.5 + sz, yaw, 0));
        }
        // Opposite spots come after each other, so two players never start side by side.
        for (int i = 0; i < spots / 2; i++) {
            a.spawns.add(ringed.get(i));
            a.spawns.add(ringed.get(i + spots / 2));
        }
        a.watch = new SavedLocation(world, x + 0.5, y + standing + 3, z + 0.5, 0, 60);
        a.out = game.fights() ? null : (double) (y + (game == GameKind.SUMO ? 6 : 2));
        if (game.breaksFloor()) {
            BitSet blocks = new BitSet();
            for (int by = r.y1(); by <= r.y2(); by++) {
                for (int bz = r.z1(); bz <= r.z2(); bz++) {
                    for (int bx = r.x1(); bx <= r.x2(); bx++) if (at(bx, by, bz).equals(floorMaterial())) blocks.set(r.index(bx, by, bz));
                }
            }
            a.floor = new Floor(floorMaterial(), r, blocks);
        }
    }
}
