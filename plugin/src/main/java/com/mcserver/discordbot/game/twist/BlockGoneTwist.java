package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Again and again one kind of block that is around somebody disappears for a while. */
final class BlockGoneTwist extends VanishingTwist {

    static final Info INFO = Info.of("block-gone", "Random block gone", "Every 15 seconds one random kind of block near you disappears for a while.", "GLASS", BlockGoneTwist::new)
            .how("You hear which one it is three seconds before. Get off it!", "It comes back after 8 seconds. Chests and what is in them always stay.");

    private static final int EVERY = 15;
    private static final int WARNING = 3;
    private static final int GONE_TICKS = 8 * 20;
    private static final int FAR = 6;

    private int clock;
    private Material next;

    /** What is around a player, so that the draw matters to them. Grass and flowers that nobody stands on don't count. */
    private Material draw(List<Player> players) {
        Block middle = stage.any(players).getLocation().getBlock();
        Set<Material> kinds = new TreeSet<>();
        for (int x = -FAR; x <= FAR; x++) {
            for (int z = -FAR; z <= FAR; z++) {
                for (int y = -FAR; y <= 3; y++) {
                    Block b = middle.getRelative(x, y, z);
                    if (b.getType().isSolid() && !WideTwist.stays(b)) kinds.add(b.getType());
                }
            }
        }
        return kinds.isEmpty() ? null : stage.any(List.copyOf(kinds));
    }

    @Override
    protected void second() {
        List<Player> players = stage.players();
        if (players.isEmpty()) return;
        clock++;
        int left = EVERY - clock % EVERY;
        if (left == WARNING) next = draw(players);
        if (next == null || left > WARNING && left != EVERY) return;
        if (left <= WARNING) {
            for (Player p : players) stage.title(p, "§c" + Stage.name(next), "§7Gone in " + left);
            return;
        }
        Material gone = next;
        next = null;
        vanisher.vanish(players, m -> m == gone);
        if (!vanisher.active()) return;
        stage.tell("§f" + Stage.name(gone) + "§7 is gone!");
        stage.later(GONE_TICKS, this::back);
    }
}
