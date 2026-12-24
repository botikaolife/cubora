package com.mcserver.discordbot.game.twist;

import org.bukkit.block.TileState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.ItemStack;

/** One block gives a whole stack. */
final class StackDropsTwist extends Twist {

    static final Info INFO = Info.of("stack-drops", "Full stacks", "Every block drops a whole stack at once.", "CHEST", StackDropsTwist::new);

    /** With so many things on the ground of one chunk, blocks drop as usual: more would make the server slow. */
    private static final int MOST_ON_GROUND = 300;

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent e) {
        if (e.getBlockState() instanceof TileState) return; // what was inside a chest must not multiply
        int lying = 0;
        for (Entity one : e.getBlock().getChunk().getEntities()) if (one instanceof Item) lying++;
        if (lying > MOST_ON_GROUND) return;
        for (Item item : e.getItems()) {
            ItemStack stack = item.getItemStack();
            stack.setAmount(stack.getMaxStackSize());
            item.setItemStack(stack);
        }
    }
}
