package com.mcserver.discordbot.game.twist;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.TileState;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.TreeMap;

/** Everyone is a hundred times luckier: treasure in ordinary blocks and creatures, and much more from every ore. */
final class LuckTwist extends Twist {

    static final Info INFO = Info.of("super-luck", "Super luck", "You are 100 times luckier: any block can hide treasure, and ores give far more.", "EMERALD", LuckTwist::new)
            .how("About one block in eight and every second creature drops a treasure on top.", "Ores drop four times as much.");

    private static final int BLOCKS = 8;
    private static final int CREATURES = 2;
    private static final int ORES = 4;
    /** What can be found, with how often each comes. */
    private static final Map<Material, Integer> TREASURE = Map.ofEntries(Map.entry(Material.IRON_INGOT, 20), Map.entry(Material.GOLD_INGOT, 14), Map.entry(Material.DIAMOND, 12),
            Map.entry(Material.EMERALD, 10), Map.entry(Material.LAPIS_LAZULI, 8), Map.entry(Material.ENDER_PEARL, 8), Map.entry(Material.GOLDEN_APPLE, 7), Map.entry(Material.EXPERIENCE_BOTTLE, 8),
            Map.entry(Material.OBSIDIAN, 4), Map.entry(Material.BLAZE_ROD, 4), Map.entry(Material.NETHERITE_SCRAP, 2), Map.entry(Material.TOTEM_OF_UNDYING, 1), Map.entry(Material.ENCHANTED_GOLDEN_APPLE, 1),
            Map.entry(Material.ELYTRA, 1));
    private static final TreeMap<Integer, Material> WHEEL = new TreeMap<>();
    private static int total;

    static {
        for (Map.Entry<Material, Integer> e : TREASURE.entrySet()) {
            WHEEL.put(total, e.getKey());
            total += e.getValue();
        }
    }

    /** @param number from 0 to just below the sum of all */
    static Material treasure(int number) {
        return WHEEL.floorEntry(number).getValue();
    }

    private ItemStack draw() {
        Material m = treasure(stage.chance(total));
        return new ItemStack(m, m.getMaxStackSize() == 1 ? 1 : 1 + stage.chance(2));
    }

    /** Last of all, so that a block somebody protects drops nothing. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (p.getGameMode() == GameMode.CREATIVE || !e.getBlock().getType().isSolid() || stage.chance(BLOCKS) != 0) return;
        Location at = e.getBlock().getLocation();
        if (Stage.crowded(at)) return;
        at.getWorld().dropItemNaturally(at, draw());
        stage.hint(p, "§aLucky!");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOre(BlockDropItemEvent e) {
        if (e.getBlockState() instanceof TileState || !e.getBlockState().getType().name().endsWith("_ORE")) return;
        for (Item item : e.getItems()) {
            ItemStack stack = item.getItemStack();
            stack.setAmount(Math.min(stack.getMaxStackSize(), stack.getAmount() * ORES));
            item.setItemStack(stack);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof Player) && e.getEntity().getKiller() != null && stage.chance(CREATURES) == 0) e.getDrops().add(draw());
    }
}
