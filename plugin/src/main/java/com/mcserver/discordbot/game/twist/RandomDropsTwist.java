package com.mcserver.discordbot.game.twist;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Every kind of block drops one item drawn for it, so it pays to try them all. */
final class RandomDropsTwist extends Twist {

    static final Info INFO = Info.of("random-drops", "Random drops", "Every kind of block drops a random item. Dirt can be a diamond, and diamonds can be dirt.", "DROPPER", RandomDropsTwist::new)
            .how("What a kind of block drops stays the same until the challenge ends. Try many, and remember the good ones!");

    /** Things that only staff should have. */
    private static final Pattern STAFF_ONLY = Pattern.compile(
            ".*(COMMAND_BLOCK|SPAWN_EGG|STRUCTURE_|JIGSAW|BARRIER|DEBUG_STICK|KNOWLEDGE_BOOK|BEDROCK|END_PORTAL_FRAME|SPAWNER|TEST_|^LIGHT$|REINFORCED_DEEPSLATE|PETRIFIED|VAULT).*|LIGHT");

    private final List<Material> items = new ArrayList<>();
    private final Map<Material, Material> drops = new HashMap<>();

    static boolean staffOnly(String material) {
        return STAFF_ONLY.matcher(material).matches();
    }

    /** Every item that players may have. */
    static List<Material> items() {
        List<Material> out = new ArrayList<>();
        for (Material m : Material.values()) if (!m.isLegacy() && m.isItem() && !m.isAir() && !staffOnly(m.name())) out.add(m);
        return out;
    }

    private Material drop(Material block) {
        if (items.isEmpty()) items.addAll(items());
        return drops.computeIfAbsent(block, m -> stage.any(items));
    }

    /** Last of all, so that a block somebody protects drops nothing. What is inside a chest still falls out as it is. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (e.getPlayer().getGameMode() == GameMode.CREATIVE || !e.isDropItems()) return;
        e.setDropItems(false);
        World world = e.getBlock().getWorld();
        world.dropItemNaturally(e.getBlock().getLocation(), new ItemStack(drop(e.getBlock().getType())));
    }
}
