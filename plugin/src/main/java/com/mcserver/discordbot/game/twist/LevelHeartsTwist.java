package com.mcserver.discordbot.game.twist;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;

/** The XP level is the number of hearts. */
final class LevelHeartsTwist extends Twist {

    static final Info INFO = Info.of("level-hearts", "Levels are hearts", "You start with three hearts, and every XP level is one more.", "EXPERIENCE_BOTTLE", LevelHeartsTwist::new)
            .how("Mine ores, smelt, breed and fight to get XP. Up to 40 hearts are possible.", "Enchanting costs levels, so it costs hearts too. Dying takes your levels.");

    private static final int FEWEST = 3;
    private static final int MOST = 40;
    private static final int USUAL = 20;

    static int hearts(int level) {
        return Math.min(MOST, FEWEST + Math.max(0, level));
    }

    @Override
    protected void second() {
        for (Player p : stage.everyone()) {
            if (p.getGameMode() == GameMode.SPECTATOR || p.isDead()) continue;
            Boosts.plus(p, "max_health", hearts(p.getLevel()) * 2 - USUAL);
        }
    }

    @Override
    protected void leave(Player p) {
        Boosts.clear(p);
    }
}
