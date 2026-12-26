package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;

import java.util.ArrayList;
import java.util.List;

/** What a player builds or breaks happens at the same place of every chunk around. */
final class CopyWorldTwist extends WideTwist {

    static final Info INFO = Info.of("copy-world", "The world copies you", "Every block you place or break is placed or broken in all the chunks around you too.", "STRUCTURE_BLOCK", CopyWorldTwist::new)
            .how("Build one house and you have a whole town. Dig one hole and there are 49.", "Copied chests are empty, and copied breaking drops nothing. Mind the holes!");

    /** Chunks to each side. */
    private static final int FAR = 3;

    /** How far away the copies are, in blocks. The place itself is not among them. */
    static List<int[]> steps() {
        List<int[]> out = new ArrayList<>();
        for (int x = -FAR; x <= FAR; x++) for (int z = -FAR; z <= FAR; z++) if (x != 0 || z != 0) out.add(new int[] {x * 16, z * 16});
        return out;
    }

    private static final List<int[]> STEPS = steps();

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (!stage.plays(e.getPlayer())) return;
        Player p = e.getPlayer();
        Block from = e.getBlock();
        stage.later(1, () -> {
            if (from.getType().isAir()) copy(p, from, null);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!stage.plays(e.getPlayer())) return;
        Player p = e.getPlayer();
        // Beds and doors are two blocks.
        List<Block> placed = e instanceof BlockMultiPlaceEvent both ? both.getReplacedBlockStates().stream().map(s -> s.getBlock()).toList() : List.of(e.getBlockPlaced());
        stage.later(1, () -> {
            for (Block b : placed) if (!b.getType().isAir()) copy(p, b, b.getBlockData());
        });
    }

    /** @param now what stands there now, or null when it was broken */
    private void copy(Player p, Block from, BlockData now) {
        for (int[] step : STEPS) {
            int x = from.getX() + step[0];
            int z = from.getZ() + step[1];
            if (!from.getWorld().isChunkLoaded(x >> 4, z >> 4)) continue;
            Block to = from.getWorld().getBlockAt(x, from.getY(), z);
            if (now == null ? to.getType().isAir() : to.getBlockData().equals(now)) continue;
            if (stays(to) || !allowed(p, to)) continue;
            if (now == null) to.setType(Material.AIR);
            else if (!now.getMaterial().isSolid() || to.getWorld().getNearbyEntities(org.bukkit.util.BoundingBox.of(to), one -> one instanceof LivingEntity).isEmpty()) {
                to.setBlockData(now, false);
            }
        }
    }
}
