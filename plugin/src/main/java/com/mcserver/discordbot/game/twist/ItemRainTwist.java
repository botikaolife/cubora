package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/** A random item for everyone, again and again. */
final class ItemRainTwist extends Twist {

    static final Info INFO = Info.of("random-item", "Random item", "Every 30 seconds each player gets a random item. Make the best of it.", "BUNDLE", ItemRainTwist::new)
            .how("Everyone gets something else, so trade with each other.", "If your pockets are full it falls to the ground in front of you.");

    private static final int SECONDS = 30;

    private final List<Material> items = RandomDropsTwist.items();
    private int clock = SECONDS - 5;

    @Override
    protected void second() {
        List<Player> players = stage.players();
        if (players.isEmpty()) return;
        int left = SECONDS - ++clock;
        if (left > 0) {
            if (left <= 3) for (Player p : players) stage.hint(p, "§eNext item in " + left + "...");
            return;
        }
        clock = 0;
        for (Player p : players) {
            Material m = stage.any(items);
            Stage.give(p, new ItemStack(m));
            stage.hint(p, "§aYou got: " + Stage.name(m));
        }
    }
}
