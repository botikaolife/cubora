package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;

/** What the twists share that change many blocks because a player changed one: land that is not theirs stays as it is. */
abstract class WideTwist extends Twist {

    private boolean asking;
    private boolean allowed;

    /** Whether claims, spawn protection and other plugins let this player break that block. Nobody counts the question as a broken block. */
    final boolean allowed(Player p, Block b) {
        asking = true;
        allowed = false;
        try {
            p.getServer().getPluginManager().callEvent(new BlockBreakEvent(b, p));
        } finally {
            asking = false;
        }
        return allowed;
    }

    /** After everybody who protects land, and before those who count. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuestion(BlockBreakEvent e) {
        if (!asking) return;
        allowed = !e.isCancelled();
        e.setCancelled(true);
    }

    /** Chests, signs, portals and bedrock are never taken away. */
    static boolean stays(Block b) {
        Material m = b.getType();
        return Vanisher.STAY.contains(m) || m.getHardness() < 0 && !b.isLiquid() || b.getState(false) instanceof TileState;
    }
}
