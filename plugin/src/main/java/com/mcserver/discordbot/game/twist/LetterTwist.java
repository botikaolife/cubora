package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Every minute, for three seconds, only the blocks that start with one letter are left. */
final class LetterTwist extends VanishingTwist {

    static final Info INFO = Info.of("letters", "Only one letter", "Every minute all blocks vanish, except those that start with the drawn letter.", "NAME_TAG", LetterTwist::new)
            .how("Every minute a letter is drawn. Get onto a block whose English name starts with it before the countdown ends.", "Then every other block is gone for 3 seconds, and whoever stands on one falls.");

    private static final int SECONDS = 60;
    private static final int GONE_TICKS = 3 * 20;
    private static final int LOOK = 10;
    private static final int TRIES = 60;

    private char letter;
    /** A block around here that will stay. */
    private Material example;
    private int left;

    static char first(Material m) {
        return m.name().charAt(0);
    }

    /** The letter of a block that lies around somebody, so that there is something to stand on. */
    private char draw(List<Player> players) {
        List<Material> seen = new ArrayList<>();
        for (int i = 0; i < TRIES; i++) {
            Player p = stage.any(players);
            Block top = p.getLocation().getBlock().getRelative(stage.chance(2 * LOOK + 1) - LOOK, 3, stage.chance(2 * LOOK + 1) - LOOK);
            for (int down = 0; down < 8 && !top.isSolid(); down++) top = top.getRelative(0, -1, 0);
            if (top.isSolid() && first(top.getType()) != letter) seen.add(top.getType());
        }
        example = seen.isEmpty() ? Material.STONE : stage.any(seen);
        return first(example);
    }

    @Override
    protected void second() {
        List<Player> players = stage.players();
        if (players.isEmpty() || vanisher.active()) return;
        if (left <= 0) {
            letter = draw(players);
            left = SECONDS;
            stage.tell("The next letter is §f" + letter + "§7. In " + SECONDS + " seconds only blocks that start with it are left, such as §f" + Stage.name(example) + "§7.");
        }
        left--;
        for (Player p : players) stage.hint(p, (left <= 5 ? "§c" : "§e") + "Only " + letter + " blocks stay in " + left + " seconds");
        if (left > 0) return;
        char now = letter;
        vanisher.vanish(players, m -> first(m) != now);
        stage.later(GONE_TICKS, this::back);
    }
}
