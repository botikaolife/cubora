package com.mcserver.discordbot.game.twist;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Every block drops something else, new each time. */
final class RandomDropsTwist extends Twist {

    static final Info INFO = Info.of("random-drops", "Random drops", "Every block drops a random item. Dirt can be a diamond, and diamonds can be dirt.", "DROPPER", RandomDropsTwist::new);

    /** Things that only staff should have. */
    private static final Pattern STAFF_ONLY = Pattern.compile(
            ".*(COMMAND_BLOCK|SPAWN_EGG|STRUCTURE_|JIGSAW|BARRIER|DEBUG_STICK|KNOWLEDGE_BOOK|BEDROCK|END_PORTAL_FRAME|SPAWNER|TEST_|^LIGHT$|REINFORCED_DEEPSLATE|PETRIFIED|VAULT).*|LIGHT");

    private final List<Material> items = new ArrayList<>();

    static boolean staffOnly(String material) {
        return STAFF_ONLY.matcher(material).matches();
    }

    private Material draw(World world) {
        if (items.isEmpty()) {
            for (Material m : Material.values()) {
                if (!m.isLegacy() && m.isItem() && !m.isAir() && !staffOnly(m.name()) && m.isEnabledByFeature(world)) items.add(m);
            }
        }
        return stage.any(items);
    }

    /** Last of all, so that a block somebody protects drops nothing. What is inside a chest still falls out as it is. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (e.getPlayer().getGameMode() == GameMode.CREATIVE || !e.isDropItems()) return;
        e.setDropItems(false);
        World world = e.getBlock().getWorld();
        world.dropItemNaturally(e.getBlock().getLocation(), new ItemStack(draw(world)));
    }
}
