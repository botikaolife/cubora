package com.mcserver.discordbot.game.twist;

import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The lava is coming: a line that rises through the world and burns whoever is below it. No block is changed, so the
 * map is as it was when the twist ends.
 */
final class RisingTwist extends Twist {

    static final Info INFO = Info.of("rising-lava", "The lava rises", "Heat climbs from below and burns everyone under its line. Keep building up!", "LAVA_BUCKET", RisingTwist::new)
            .how("The heat starts 20 blocks below you and rises 80 blocks. Your height and its height are above your hotbar.", "Take blocks with you and build a tower. Whoever dies is out, and the last one standing wins.");

    private static final int START_BELOW = 20;
    private static final int RISE = 80;
    private static final double DAMAGE = 2;

    private int line = Integer.MIN_VALUE;
    private int bottom;
    private int clock;
    private final Set<UUID> played = new HashSet<>();
    private final Set<UUID> out = new HashSet<>();

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        UUID u = e.getEntity().getUniqueId();
        if (!played.contains(u) || !out.add(u)) return;
        long left = played.stream().filter(one -> !out.contains(one)).count();
        if (left == 0) stage.finish("Nobody is left. The heat got up to height " + line + ".");
        else stage.tell("§f" + e.getEntity().getName() + "§7 is out. Still in: " + left + ".");
    }

    @Override
    protected void leave(Player p) {
        played.remove(p.getUniqueId());
    }

    @Override
    protected void second() {
        List<Player> players = stage.players().stream().filter(p -> p.getWorld().getEnvironment() == World.Environment.NORMAL && !out.contains(p.getUniqueId())).toList();
        if (players.isEmpty()) return;
        if (line == Integer.MIN_VALUE) {
            bottom = players.stream().mapToInt(p -> p.getLocation().getBlockY()).min().orElse(64) - START_BELOW;
            line = bottom;
            stage.tell("The heat rises from height " + bottom + " to " + (bottom + RISE) + ".");
        }
        for (Player p : players) played.add(p.getUniqueId());
        if (played.size() > 1 && players.size() == 1 && out.size() >= played.size() - 1) {
            stage.finish(players.get(0).getName() + " is the last one standing and wins!");
            return;
        }
        if (line >= bottom + RISE) {
            stage.finish("The heat is at its highest. Survived: " + String.join(", ", players.stream().map(Player::getName).toList()) + ".");
            return;
        }
        if (++clock % Math.max(1, stage.number("lava-seconds")) == 0) line++;
        for (Player p : players) {
            int above = p.getLocation().getBlockY() - line;
            stage.hint(p, (above <= 3 ? "§c" : "§6") + "Heat at height " + line + " · you are at " + p.getLocation().getBlockY());
            if (above < 0) {
                p.damage(DAMAGE);
                p.setFireTicks(30);
            } else if (above <= 6) {
                p.spawnParticle(Particle.LAVA, p.getLocation().add(0, -above, 0), 20, 3, 0, 3);
            }
        }
    }
}
