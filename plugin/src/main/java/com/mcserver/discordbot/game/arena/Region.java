package com.mcserver.discordbot.game.arena;

/** A box of whole blocks, corners included. Pure. */
public record Region(int x1, int y1, int z1, int x2, int y2, int z2) {

    public static Region of(int[] a, int[] b) {
        return new Region(Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]),
                Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2]));
    }

    public long volume() {
        return (long) sizeX() * sizeY() * sizeZ();
    }

    public int sizeX() { return x2 - x1 + 1; }
    public int sizeY() { return y2 - y1 + 1; }
    public int sizeZ() { return z2 - z1 + 1; }

    public boolean hasBlock(int x, int y, int z) {
        return x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2;
    }

    /** True for a place inside the box or at most {@code margin} blocks away from it. */
    public boolean near(double x, double y, double z, double margin) {
        return x >= x1 - margin && x < x2 + 1 + margin && y >= y1 - margin && y < y2 + 1 + margin && z >= z1 - margin && z < z2 + 1 + margin;
    }

    public boolean overlaps(Region o) {
        return x1 <= o.x2 && o.x1 <= x2 && y1 <= o.y2 && o.y1 <= y2 && z1 <= o.z2 && o.z1 <= z2;
    }

    /** The number of a block in this box, for {@link Floor}. */
    int index(int x, int y, int z) {
        return ((y - y1) * sizeZ() + (z - z1)) * sizeX() + (x - x1);
    }
}
