package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/** Everyone starts with a gift: what one needs for the first day, and one big surprise. Once for each player and world. */
final class GiftTwist extends Twist {

    static final Info INFO = Info.of("start-gift", "Start gift", "Everyone starts with tools, food, a bed and one big surprise.", "CAKE", GiftTwist::new)
            .how("Every player gets the gift once in this world. It goes well with any other challenge.");

    private static final NamespacedKey GOT = new NamespacedKey("cubora", "start_gift");
    private static final List<ItemStack> USUAL = List.of(new ItemStack(Material.STONE_SWORD), new ItemStack(Material.IRON_PICKAXE), new ItemStack(Material.IRON_AXE), new ItemStack(Material.SHIELD),
            new ItemStack(Material.COOKED_BEEF, 32), new ItemStack(Material.TORCH, 32), new ItemStack(Material.OAK_PLANKS, 64), new ItemStack(Material.RED_BED));
    private static final List<List<ItemStack>> BIG = List.of(
            List.of(new ItemStack(Material.ELYTRA), new ItemStack(Material.FIREWORK_ROCKET, 32)),
            List.of(new ItemStack(Material.DIAMOND_CHESTPLATE), new ItemStack(Material.DIAMOND_HELMET)),
            List.of(new ItemStack(Material.DIAMOND_PICKAXE), new ItemStack(Material.DIAMOND_SWORD)),
            List.of(new ItemStack(Material.TOTEM_OF_UNDYING), new ItemStack(Material.GOLDEN_APPLE, 5)),
            List.of(new ItemStack(Material.ENDER_PEARL, 16), new ItemStack(Material.OBSIDIAN, 14)),
            List.of(new ItemStack(Material.TNT, 32), new ItemStack(Material.FLINT_AND_STEEL)));

    @Override
    protected void enter(Player p) {
        // The first world of the challenge stands for its Nether and End too.
        String here = stage.home();
        String before = p.getPersistentDataContainer().getOrDefault(GOT, PersistentDataType.STRING, "");
        if (!stage.plays(p) || List.of(before.split("/")).contains(here)) return;
        p.getPersistentDataContainer().set(GOT, PersistentDataType.STRING, before.isEmpty() ? here : before + "/" + here);
        for (ItemStack one : USUAL) Stage.give(p, one.clone());
        List<ItemStack> big = stage.any(BIG);
        for (ItemStack one : big) Stage.give(p, one.clone());
        stage.tell("§f" + p.getName() + "§7's surprise: §f" + Stage.name(big.get(0).getType()) + "§7!");
    }
}
