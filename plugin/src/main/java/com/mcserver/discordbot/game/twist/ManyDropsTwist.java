package com.mcserver.discordbot.game.twist;

import org.bukkit.Location;
import org.bukkit.block.TileState;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Blocks and creatures drop a hundred times as much. */
final class ManyDropsTwist extends Twist {

    static final Info INFO = Info.of("many-drops", "Drops x100", "Every block and every creature drops 100 times as much.", "DIAMOND_ORE", ManyDropsTwist::new)
            .how("One diamond ore is 100 diamonds, one cow is a feast.", "Things that do not stack, such as tools, come ten times at most.");

    private static final int MOST_SINGLE = 10;

    /** The amounts of the stacks that something becomes. */
    static List<Integer> stacks(int amount, int times, int stack) {
        int left = stack == 1 ? Math.min(MOST_SINGLE, amount * times) : amount * times;
        List<Integer> out = new ArrayList<>();
        for (; left > 0; left -= stack) out.add(Math.min(stack, left));
        return out;
    }

    private List<ItemStack> many(ItemStack one) {
        List<ItemStack> out = new ArrayList<>();
        for (int amount : stacks(one.getAmount(), stage.number("drops-times"), one.getMaxStackSize())) out.add(one.asQuantity(amount));
        return out;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent e) {
        Location at = e.getBlock().getLocation().add(0.5, 0.3, 0.5);
        if (e.getBlockState() instanceof TileState || Stage.crowded(at)) return; // what was inside a chest must not multiply
        for (Item item : List.copyOf(e.getItems())) {
            List<ItemStack> all = many(item.getItemStack());
            if (all.isEmpty()) continue;
            item.setItemStack(all.get(0));
            for (ItemStack more : all.subList(1, all.size())) at.getWorld().dropItemNaturally(at, more);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        if (e.getEntity() instanceof Player || Stage.crowded(e.getEntity().getLocation())) return;
        List<ItemStack> all = new ArrayList<>();
        for (ItemStack one : e.getDrops()) if (one != null && !one.getType().isAir()) all.addAll(many(one));
        e.getDrops().clear();
        e.getDrops().addAll(all);
    }
}
