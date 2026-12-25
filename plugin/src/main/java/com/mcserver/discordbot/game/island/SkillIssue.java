package com.mcserver.discordbot.game.island;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * {@code /skillissue}: what somebody needs who broke their cobblestone generator. Only what is really missing on them,
 * around them and in the chests there, so it can't be used to collect lava. Main thread.
 */
final class SkillIssue {

    /** How far around the player and the middle of the island it looks, sideways and up and down. */
    private static final int FAR = 12, HIGH = 8;

    private SkillIssue() { }

    /** @param centre the middle of the island */
    static List<ItemStack> missing(Player p, Location centre) {
        List<ItemStack> has = new ArrayList<>(Arrays.asList(p.getInventory().getContents()));
        boolean lava = false;
        boolean water = false;
        boolean tree = false;
        for (Location around : List.of(p.getLocation(), centre)) {
            World w = around.getWorld();
            for (int x = -FAR; x <= FAR; x++) {
                for (int y = -HIGH; y <= HIGH; y++) {
                    for (int z = -FAR; z <= FAR; z++) {
                        Block b = w.getBlockAt(around.getBlockX() + x, around.getBlockY() + y, around.getBlockZ() + z);
                        Material m = b.getType();
                        if (m.isAir()) continue;
                        if ((m == Material.CHEST || m == Material.TRAPPED_CHEST || m == Material.BARREL) && b.getState() instanceof Container box) has.addAll(Arrays.asList(box.getInventory().getContents()));
                        lava |= m == Material.LAVA && b.getBlockData() instanceof Levelled l && l.getLevel() == 0;
                        water |= m == Material.ICE || m == Material.WATER && b.getBlockData() instanceof Levelled l && l.getLevel() == 0;
                        tree |= Tag.SAPLINGS.isTagged(m) || Tag.LEAVES.isTagged(m);
                    }
                }
            }
        }
        for (ItemStack i : has) {
            if (i == null) continue;
            lava |= i.getType() == Material.LAVA_BUCKET;
            water |= i.getType() == Material.ICE || i.getType() == Material.WATER_BUCKET;
            tree |= Tag.SAPLINGS.isTagged(i.getType());
        }
        List<ItemStack> out = new ArrayList<>();
        if (!lava) out.add(new ItemStack(Material.LAVA_BUCKET));
        if (!water) out.add(new ItemStack(Material.ICE, 2));
        if (!tree) out.add(new ItemStack(Material.OAK_SAPLING));
        return out;
    }
}
