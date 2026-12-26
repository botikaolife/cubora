package com.mcserver.discordbot.game.twist;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/** Break one block, and every block of its kind around it breaks too. */
final class BreakAllTwist extends WideTwist {

    static final Info INFO = Info.of("break-all", "One breaks them all", "Break a block, and every block of the same kind around you breaks too.", "NETHERITE_PICKAXE", BreakAllTwist::new)
            .how("One stone, and all the stone near you is gone. Look at what you stand on first!", "You get what they drop, up to 256 of each thing.");

    private static final int FAR = 12;
    private static final int HIGH = 12;
    private static final int MOST = 3000;
    private static final int EACH_TICK = 150;
    private static final int MOST_DROPS = 256;

    /** One wave: the blocks still to go, the nearest first. */
    private static final class Wave {
        final Player by;
        final Material kind;
        final Location at;
        final List<ItemStack> each;
        final Deque<Block> left;
        int broken;

        Wave(Player by, Material kind, Location at, List<ItemStack> each, Deque<Block> left) {
            this.by = by;
            this.kind = kind;
            this.at = at;
            this.each = each;
            this.left = left;
        }
    }

    private final Deque<Wave> waves = new ArrayDeque<>();
    private boolean moving;

    /** How many of one thing the whole wave drops. */
    static int drops(int each, int blocks) {
        return (int) Math.min(MOST_DROPS, (long) each * blocks);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Block from = e.getBlock();
        Material kind = from.getType();
        if (!stage.plays(p) || kind.isAir() || stays(from) || waves.stream().anyMatch(w -> w.by == p)) return;
        Collection<ItemStack> drops = e.isDropItems() ? from.getDrops(p.getInventory().getItemInMainHand(), p) : List.of();
        List<Block> found = new ArrayList<>();
        int low = Math.max(from.getWorld().getMinHeight(), from.getY() - HIGH);
        int high = Math.min(from.getWorld().getMaxHeight() - 1, from.getY() + HIGH);
        for (int x = -FAR; x <= FAR; x++) {
            for (int z = -FAR; z <= FAR; z++) {
                if (!from.getWorld().isChunkLoaded(from.getX() + x >> 4, from.getZ() + z >> 4)) continue;
                for (int y = low; y <= high; y++) {
                    Block b = from.getWorld().getBlockAt(from.getX() + x, y, from.getZ() + z);
                    if (b.getType() == kind && !b.equals(from)) found.add(b);
                }
            }
        }
        if (found.isEmpty()) return;
        Location middle = from.getLocation();
        found.sort(Comparator.comparingDouble(b -> b.getLocation().distanceSquared(middle)));
        waves.add(new Wave(p, kind, middle.clone().add(0.5, 0.5, 0.5), List.copyOf(drops), new ArrayDeque<>(found.subList(0, Math.min(MOST, found.size())))));
        if (!moving) {
            moving = true;
            stage.later(1, this::move);
        }
    }

    private void move() {
        for (Wave w : List.copyOf(waves)) {
            for (int i = 0; i < EACH_TICK && !w.left.isEmpty(); i++) {
                Block b = w.left.poll();
                if (b.getType() != w.kind || !allowed(w.by, b)) continue;
                b.setType(Material.AIR, i % 10 == 0); // sand falls and water flows, without every block telling its neighbours
                w.broken++;
            }
            if (!w.left.isEmpty()) continue;
            waves.remove(w);
            if (Stage.crowded(w.at)) continue;
            for (ItemStack one : w.each) {
                int amount = drops(one.getAmount(), w.broken);
                for (; amount > 0; amount -= one.getMaxStackSize()) w.at.getWorld().dropItemNaturally(w.at, one.asQuantity(Math.min(amount, one.getMaxStackSize())));
            }
        }
        moving = !waves.isEmpty();
        if (moving) stage.later(1, this::move);
    }

    @Override
    protected void stop() {
        waves.clear();
    }
}
