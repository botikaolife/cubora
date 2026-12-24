package com.mcserver.discordbot.game.twist;

import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Natural ground burns whoever stands on it for more than a moment. */
final class LavaFloorTwist extends Twist {

    static final Info INFO = Info.of("lava-floor", "The floor is lava", "Earth, stone and sand burn you after three seconds. Stay on wood, leaves, water or cobblestone.", "LAVA_BUCKET",
            LavaFloorTwist::new);

    private static final int FREE_SECONDS = 3;
    private static final double DAMAGE = 1;
    private static final int GRACE = 10;

    /** For how many seconds each player has been on the ground. */
    private final Map<UUID, Integer> burning = new HashMap<>();

    @Override
    protected void enter(Player p) {
        burning.put(p.getUniqueId(), -GRACE);
    }

    @Override
    protected void second() {
        for (Player p : stage.players()) {
            Block floor = stage.floor(p);
            int before = burning.getOrDefault(p.getUniqueId(), 0);
            if (before < 0) { // time to look around after arriving
                burning.put(p.getUniqueId(), before + 1);
                stage.hint(p, "§6The floor turns to lava in " + -before + "...");
                continue;
            }
            if (floor == null) continue; // a jump does not cool anyone down
            if (!Stage.natural(floor)) {
                burning.put(p.getUniqueId(), 0);
                continue;
            }
            int now = before + 1;
            burning.put(p.getUniqueId(), now);
            p.getWorld().spawnParticle(Particle.LAVA, p.getLocation(), 3);
            if (now > FREE_SECONDS) {
                stage.hint(p, "§cThe floor is lava!");
                p.damage(DAMAGE);
            } else stage.hint(p, "§6The floor gets hot! Get off it.");
        }
    }

    @Override
    protected void leave(Player p) {
        burning.remove(p.getUniqueId());
    }
}
