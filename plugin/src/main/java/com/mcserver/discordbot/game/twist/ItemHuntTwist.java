package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A race: everyone looks for the same item, and whoever has it first gets a point. */
final class ItemHuntTwist extends Twist {

    static final Info INFO = Info.of("item-hunt", "Item hunt", "Everyone looks for the same item. Who has it first gets a point, and five points win.", "SPYGLASS", ItemHuntTwist::new)
            .how("The item is always shown above your hotbar. Mine it, craft it or take it from somebody.", "Nobody found it after five minutes? Then another one is drawn.");

    private static final int SECONDS = 5 * 60;
    private static final int POINTS = 5;
    /** Things one can get within some minutes of a new world. */
    static final List<Material> GOALS = List.of(Material.CRAFTING_TABLE, Material.STONE_PICKAXE, Material.FURNACE, Material.TORCH, Material.CHEST, Material.LADDER, Material.OAK_BOAT, Material.BOWL,
            Material.STONE_HOE, Material.CHARCOAL, Material.GLASS, Material.WHITE_BED, Material.BREAD, Material.LEATHER, Material.FEATHER, Material.BONE, Material.STRING, Material.ROTTEN_FLESH,
            Material.IRON_INGOT, Material.BUCKET, Material.SHEARS, Material.SHIELD, Material.FLINT_AND_STEEL, Material.ITEM_FRAME, Material.PAINTING, Material.CAMPFIRE, Material.FLOWER_POT,
            Material.STONE_BRICKS, Material.SMOKER, Material.COPPER_INGOT, Material.GOLD_INGOT, Material.LEVER, Material.BARREL, Material.OAK_SIGN, Material.PAPER, Material.COOKED_MUTTON,
            Material.COOKED_CHICKEN, Material.GUNPOWDER, Material.FISHING_ROD, Material.BOW);

    private Material goal;
    private int left;
    private final Map<UUID, Integer> score = new HashMap<>();

    @Override
    protected void second() {
        List<Player> players = stage.players();
        if (players.isEmpty()) return;
        if (goal != null) {
            for (Player p : players) {
                if (!p.getInventory().contains(goal)) continue;
                int points = score.merge(p.getUniqueId(), 1, Integer::sum);
                if (points >= POINTS) {
                    stage.finish(p.getName() + " found five items first and wins the item hunt!");
                    return;
                }
                stage.tell("§f" + p.getName() + "§7 found it first! Points: " + points);
                goal = null;
                break;
            }
        }
        if (goal == null || left <= 0) {
            if (goal != null) stage.tell("Nobody found it. Here is another one.");
            // Not what somebody has in their pockets already.
            List<Material> open = GOALS.stream().filter(m -> m != goal && players.stream().noneMatch(p -> p.getInventory().contains(m))).toList();
            goal = stage.any(open.isEmpty() ? GOALS : open);
            left = SECONDS;
            for (Player p : players) stage.title(p, "§e" + Stage.name(goal), "§7Find it first!");
            stage.tell("Find this item: §f" + Stage.name(goal));
        }
        left--;
        for (Player p : players) stage.hint(p, "§eFind: " + Stage.name(goal) + " §7(" + left / 60 + ":" + String.format("%02d", left % 60) + ")");
    }
}
