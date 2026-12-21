package com.mcserver.discordbot.game.mode;

/** Pure maths for plot and island layouts, unit tested without a server. */
public final class Grid {

    public record Cell(int x, int z) { }

    /** Blocks between two island centres. Larger than the largest island, so islands never touch. */
    public static final int ISLAND_GAP = 512;

    private Grid() { }

    /** The plot at a block, or null on a road. Plots start at multiples of {@code size + road}. */
    public static Cell plotAt(int x, int z, int size, int road) {
        int pitch = size + road;
        if (Math.floorMod(x, pitch) >= size || Math.floorMod(z, pitch) >= size) return null;
        return new Cell(Math.floorDiv(x, pitch), Math.floorDiv(z, pitch));
    }

    /** The n-th cell (from 0) of a square spiral around 0,0: every cell is visited once, nearest rings first. */
    public static Cell spiral(int n) {
        if (n <= 0) return new Cell(0, 0);
        int ring = (int) Math.ceil((Math.sqrt(n + 1.0) - 1) / 2);
        int side = 2 * ring;
        int first = (side - 1) * (side - 1); // cells in all inner rings
        int step = n - first;
        int leg = step / side;
        int along = step % side;
        return switch (leg) {
            case 0 -> new Cell(ring, -ring + 1 + along);
            case 1 -> new Cell(ring - 1 - along, ring);
            case 2 -> new Cell(-ring, ring - 1 - along);
            default -> new Cell(-ring + 1 + along, -ring);
        };
    }

    /** The island cell whose centre is nearest to a block. */
    public static Cell islandCell(int x, int z) {
        return new Cell(Math.floorDiv(x + ISLAND_GAP / 2, ISLAND_GAP), Math.floorDiv(z + ISLAND_GAP / 2, ISLAND_GAP));
    }

    /** True when a block lies in the square of side {@code size} around a centre. */
    public static boolean within(int x, int z, int centreX, int centreZ, int size) {
        int half = size / 2;
        return x >= centreX - half && x < centreX - half + size && z >= centreZ - half && z < centreZ - half + size;
    }
}
