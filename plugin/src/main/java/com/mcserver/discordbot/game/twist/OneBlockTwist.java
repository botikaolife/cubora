package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Only one kind of block is safe to stand on, and it changes. */
final class OneBlockTwist extends Twist {

    static final Info INFO = Info.of("one-block", "One safe block", "You may only stand on one kind of block. It changes every two minutes.", "GRASS_BLOCK", OneBlockTwist::new)
            .how("The safe block is always shown above your hotbar.", "Each time it changes you get 16 of the new one, and 20 seconds before the others begin to hurt.",
                    "Everything else burns after three seconds. Jumping, swimming and climbing are fine.");

    private static final int SECONDS = 120;
    /** Time to get to a new safe block. */
    private static final int GRACE = 20;
    private static final int GRACE_AGAIN = 10;
    private static final int FREE_SECONDS = 3;
    private static final int GIFT = 16;
    private static final int LOOK = 10;
    private static final int TRIES = 60;
    private static final double DAMAGE = 1;
    /** When nothing that fits lies around. */
    private static final List<Material> USUAL = List.of(Material.OAK_PLANKS, Material.COBBLESTONE, Material.OAK_LOG, Material.WHITE_WOOL, Material.DIRT, Material.STONE);

    private Material safe;
    private int age;
    /** For how many seconds each player has stood on something else; below 0 they have time left. */
    private final Map<UUID, Integer> wrong = new HashMap<>();
    private final Set<UUID> gifted = new HashSet<>();

    /** Whether one can carry it, place it anywhere and stand on it: no falling sand, no plants, no half blocks. */
    static boolean fits(Material m) {
        return m.isItem() && m.isSolid() && m.isOccluding() && !m.hasGravity() && !RandomDropsTwist.staffOnly(m.name()) && !m.name().contains("ORE") && !m.name().contains("CHEST");
    }

    /** Draws a block that lies around somebody. */
    private Material draw(List<Player> players) {
        List<Material> seen = new ArrayList<>();
        for (int i = 0; i < TRIES; i++) {
            Player p = stage.any(players);
            Block top = p.getLocation().getBlock().getRelative(stage.chance(2 * LOOK + 1) - LOOK, 3, stage.chance(2 * LOOK + 1) - LOOK);
            for (int down = 0; down < 8 && !top.isSolid(); down++) top = top.getRelative(0, -1, 0);
            if (top.getRelative(0, 1, 0).isPassable() && top.getType() != safe && fits(top.getType())) seen.add(top.getType());
        }
        return stage.any(seen.isEmpty() ? USUAL.stream().filter(m -> m != safe).toList() : seen);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        wrong.put(e.getPlayer().getUniqueId(), -GRACE_AGAIN);
    }

    @Override
    protected void leave(Player p) {
        wrong.remove(p.getUniqueId());
    }

    @Override
    protected void second() {
        List<Player> players = stage.players();
        if (players.isEmpty()) return;
        if (safe == null || age >= SECONDS) {
            safe = draw(players);
            age = 0;
            wrong.clear();
            gifted.clear();
            stage.tell("The safe block is now §f" + Stage.name(safe) + "§7. You have " + GRACE + " seconds to get on one.");
            for (Player p : players) stage.title(p, "§a" + Stage.name(safe), "§7is the safe block now");
        }
        age++;
        for (Player p : players) {
            if (gifted.add(p.getUniqueId())) Stage.give(p, new ItemStack(safe, GIFT));
            Block floor = stage.floor(p);
            int before = wrong.getOrDefault(p.getUniqueId(), 0);
            boolean off = age > GRACE && floor != null && floor.getType() != safe;
            int now = before < 0 ? before + 1 : off ? before + 1 : floor == null ? before : 0;
            wrong.put(p.getUniqueId(), now);
            int left = Math.max(GRACE - age, -now);
            stage.hint(p, (off ? "§c" : "§a") + "Safe block: " + Stage.name(safe) + (left > 0 ? " (" + left + ")" : ""));
            if (off && now > FREE_SECONDS) p.damage(DAMAGE);
        }
    }
}
