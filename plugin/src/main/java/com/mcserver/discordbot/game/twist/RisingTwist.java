package com.mcserver.discordbot.game.twist;

import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * The lava is coming: a line that rises through the world and burns whoever is below it. No block is changed, so the
 * map is as it was when the twist ends.
 */
final class RisingTwist extends Twist {

    static final Info INFO = Info.of("rising-lava", "The lava rises", "Heat climbs from below and burns everyone under its line. Keep building up!", "LAVA_BUCKET", RisingTwist::new);

    private static final int SECONDS_PER_BLOCK = 6;
    private static final int START_BELOW = 20;
    private static final int RISE = 80;
    private static final double DAMAGE = 2;

    private int line = Integer.MIN_VALUE;
    private int bottom;
    private int clock;

    @Override
    protected void second() {
        List<Player> players = stage.players().stream().filter(p -> p.getWorld().getEnvironment() == World.Environment.NORMAL).toList();
        if (players.isEmpty()) return;
        if (line == Integer.MIN_VALUE || line > bottom + RISE) {
            String again = line == Integer.MIN_VALUE ? "starts" : "starts again";
            bottom = players.stream().mapToInt(p -> p.getLocation().getBlockY()).min().orElse(64) - START_BELOW;
            line = bottom;
            stage.tell("The lava " + again + " from height " + bottom + ".");
        }
        if (++clock % SECONDS_PER_BLOCK == 0) line++;
        for (Player p : players) {
            int above = p.getLocation().getBlockY() - line;
            stage.hint(p, (above <= 3 ? "§c" : "§6") + "Lava at height " + line + " · you are at " + p.getLocation().getBlockY());
            if (above < 0) {
                p.damage(DAMAGE);
                p.setFireTicks(30);
            } else if (above <= 6) {
                p.spawnParticle(Particle.LAVA, p.getLocation().add(0, -above, 0), 20, 3, 0, 3);
            }
        }
    }
}
