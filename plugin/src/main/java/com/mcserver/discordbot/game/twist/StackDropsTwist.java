package com.mcserver.discordbot.game.twist;

import org.bukkit.block.TileState;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.ItemStack;

/** One block gives a whole stack. */
final class StackDropsTwist extends Twist {

    static final Info INFO = Info.of("stack-drops", "Full stacks", "Every block drops a whole stack at once.", "CHEST", StackDropsTwist::new)
            .how("Works with every block that drops something. Things that do not stack, such as tools, come one by one.");

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent e) {
        if (e.getBlockState() instanceof TileState) return; // what was inside a chest must not multiply
        if (Stage.crowded(e.getBlock().getLocation())) return;
        for (Item item : e.getItems()) {
            ItemStack stack = item.getItemStack();
            stack.setAmount(stack.getMaxStackSize());
            item.setItemStack(stack);
        }
    }
}
