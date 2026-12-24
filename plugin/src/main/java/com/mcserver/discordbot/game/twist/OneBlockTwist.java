package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Only one kind of block is safe to stand on, and it changes. */
final class OneBlockTwist extends Twist {

    static final Info INFO = Info.of("one-block", "One safe block", "You may only stand on one kind of block. It changes every two minutes.", "GRASS_BLOCK", OneBlockTwist::new);

    private static final int SECONDS = 120;
    /** Time to get to a new safe block. */
    private static final int GRACE = 20;
    private static final int LOOK = 10;
    private static final int TRIES = 60;
    private static final double DAMAGE = 1;

    private Material safe;
    private int age;

    /** Draws a block that lies around somebody, so that it can be reached. */
    private Material draw(List<Player> players) {
        List<Material> seen = new ArrayList<>();
        for (int i = 0; i < TRIES; i++) {
            Player p = stage.any(players);
            Block top = p.getLocation().getBlock().getRelative(stage.chance(2 * LOOK + 1) - LOOK, 3, stage.chance(2 * LOOK + 1) - LOOK);
            for (int down = 0; down < 8 && !top.isSolid(); down++) top = top.getRelative(0, -1, 0);
            if (top.isSolid() && top.getRelative(0, 1, 0).isPassable() && top.getType() != safe) seen.add(top.getType());
        }
        return seen.isEmpty() ? safe : stage.any(seen);
    }

    static String name(Material m) {
        return m.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    @Override
    protected void second() {
        List<Player> players = stage.players();
        if (players.isEmpty()) return;
        if (safe == null || age >= SECONDS) {
            safe = draw(players);
            if (safe == null) return; // everyone is in the air or in water
            age = 0;
            stage.tell("The safe block is now §f" + name(safe) + "§7. You have " + GRACE + " seconds to get there.");
        }
        age++;
        for (Player p : players) {
            Block floor = stage.floor(p);
            boolean wrong = age > GRACE && floor != null && floor.getType() != safe;
            stage.hint(p, (wrong ? "§c" : "§a") + "Safe block: " + name(safe) + (age <= GRACE ? " (" + (GRACE - age) + ")" : ""));
            if (wrong) p.damage(DAMAGE);
        }
    }
}
