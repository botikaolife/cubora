package com.mcserver.discordbot.game.teleport;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.EnumSet;
import java.util.Set;

/** Decides whether a spot is safe to stand on, and finds a safe spot next to a blocked one. */
public final class SafeLocation {

    private static final Set<Material> HARMFUL = EnumSet.of(
            Material.LAVA, Material.MAGMA_BLOCK, Material.CACTUS, Material.FIRE, Material.SOUL_FIRE,
            Material.CAMPFIRE, Material.SOUL_CAMPFIRE, Material.SWEET_BERRY_BUSH, Material.POWDER_SNOW,
            Material.WITHER_ROSE, Material.POINTED_DRIPSTONE, Material.COBWEB, Material.NETHER_PORTAL,
            Material.END_PORTAL, Material.END_GATEWAY);

    private SafeLocation() { }

    /** Two free, non-harmful, non-liquid blocks for the body and a solid, non-harmful block underneath. */
    public static boolean isSafe(Location loc) {
        World world = loc.getWorld();
        if (world == null) return false;
        int y = loc.getBlockY();
        if (y <= world.getMinHeight() || y >= world.getMaxHeight() - 2) return false;
        if (world.getEnvironment() == World.Environment.NETHER && y >= 127) return false; // on top of the bedrock roof
        if (!world.getWorldBorder().isInside(loc)) return false;

        Block feet = loc.getBlock();
        Block head = feet.getRelative(BlockFace.UP);
        Block floor = feet.getRelative(BlockFace.DOWN);
        if (!bodyFree(feet) || !bodyFree(head)) return false;
        Material under = floor.getType();
        return under.isSolid() && !HARMFUL.contains(under) && !floor.isLiquid();
    }

    private static boolean bodyFree(Block block) {
        return block.isPassable() && !block.isLiquid() && !HARMFUL.contains(block.getType());
    }

    /**
     * The location itself when it is safe, otherwise the nearest safe spot within 2 blocks vertically and
     * 1 block sideways (so a home whose floor was dug out or whose bed got a roof still works). Null if none.
     */
    public static Location adjust(Location original) {
        if (isSafe(original)) return original;
        World world = original.getWorld();
        if (world == null) return null;
        int baseX = original.getBlockX();
        int baseY = original.getBlockY();
        int baseZ = original.getBlockZ();
        int[] dys = {0, 1, -1, 2, -2};
        for (int dy : dys) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dy == 0 && dx == 0 && dz == 0) continue; // already tested
                    Location candidate = new Location(world, baseX + dx + 0.5, baseY + dy, baseZ + dz + 0.5,
                            original.getYaw(), original.getPitch());
                    if (isSafe(candidate)) return candidate;
                }
            }
        }
        return null;
    }
}
