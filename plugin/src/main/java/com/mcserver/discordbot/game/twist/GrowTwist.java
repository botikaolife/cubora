package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.compat.ServerCompat;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Whoever digs grows. Dying makes you small again. */
final class GrowTwist extends Twist {

    static final Info INFO = Info.of("grow", "Grow as you mine", "Every 20 blocks you break, you get bigger. Dying makes you small again.", "BONE_MEAL", GrowTwist::new)
            .how("You can get four times as big, and reach further then.", "Whoever is big does not fit into small caves, so dig wide.")
            .needs("1.20.5", () -> ServerCompat.attribute("scale") != null);

    private static final int BLOCKS = 20;
    private static final int MOST = 12;
    private static final double STEP = 0.25;

    private final Map<UUID, Integer> mined = new HashMap<>();

    /** How much is added to the usual size of 1. */
    static double extra(int blocks) {
        return Math.min(MOST, blocks / BLOCKS) * STEP;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (p.getGameMode() == GameMode.CREATIVE || !e.getBlock().getType().isSolid()) return;
        int now = mined.merge(p.getUniqueId(), 1, Integer::sum);
        if (now % BLOCKS == 0 && now <= MOST * BLOCKS) stage.hint(p, "§aYou grow!");
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        mined.remove(e.getEntity().getUniqueId());
    }

    @Override
    protected void second() {
        for (Player p : stage.everyone()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            double extra = extra(mined.getOrDefault(p.getUniqueId(), 0));
            Boosts.times(p, "scale", extra);
            Boosts.times(p, "block_interaction_range", extra);
            Boosts.plus(p, "step_height", Math.min(1, extra));
        }
    }

    @Override
    protected void leave(Player p) {
        Boosts.clear(p);
    }
}
