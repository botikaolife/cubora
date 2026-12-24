package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Takes blocks around players away for a moment and puts them back exactly as they were. Chests, signs and other blocks
 * that hold something stay, and so do portals and bedrock, so nothing can be lost. Main thread only.
 */
final class Vanisher {

    private static final int DOWN = 10;
    private static final int UP = 8;
    private static final Set<Material> STAY = Set.of(Material.BEDROCK, Material.BARRIER, Material.END_PORTAL, Material.END_PORTAL_FRAME,
            Material.END_GATEWAY, Material.NETHER_PORTAL, Material.MOVING_PISTON, Material.PISTON_HEAD);

    private final Map<Block, BlockData> gone = new LinkedHashMap<>();

    boolean active() {
        return !gone.isEmpty();
    }

    boolean holds(Block block) {
        return gone.containsKey(block);
    }

    void vanish(List<Player> players, Predicate<Material> goes) {
        int radius = players.size() > 3 ? 8 : 12; // many players far apart must not stall the server
        Map<Material, Boolean> keeps = new HashMap<>();
        for (Player p : players) {
            Block middle = p.getLocation().getBlock();
            int low = Math.max(middle.getWorld().getMinHeight(), middle.getY() - DOWN);
            int high = Math.min(middle.getWorld().getMaxHeight() - 1, middle.getY() + UP);
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    for (int y = low; y <= high; y++) {
                        Block b = middle.getWorld().getBlockAt(middle.getX() + x, y, middle.getZ() + z);
                        Material m = b.getType();
                        if (m.isAir() || STAY.contains(m) || !goes.test(m) || keeps.computeIfAbsent(m, k -> b.getState() instanceof TileState)) continue;
                        gone.put(b, b.getBlockData());
                        b.setType(Material.AIR, false);
                    }
                }
            }
        }
    }

    /** Puts everything back, and lifts whoever would now be inside a block. */
    void restore(List<Player> players) {
        if (gone.isEmpty()) return;
        gone.forEach((block, data) -> block.setBlockData(data, false));
        gone.clear();
        for (Player p : players) {
            Block feet = p.getLocation().getBlock();
            if (free(feet)) continue;
            Block up = feet;
            while (up.getY() < up.getWorld().getMaxHeight() - 2 && !free(up)) up = up.getRelative(0, 1, 0);
            p.setFallDistance(0);
            p.teleport(up.getLocation().add(0.5, 0, 0.5).setDirection(p.getLocation().getDirection()), PlayerTeleportEvent.TeleportCause.UNKNOWN);
        }
    }

    private static boolean free(Block feet) {
        return !feet.getType().isSolid() && !feet.getRelative(0, 1, 0).getType().isSolid();
    }
}
