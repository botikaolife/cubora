package com.mcserver.discordbot.game.gui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** Tiny builder for menu items. Text uses {@code §} colour codes. */
public final class Items {

    private Items() { }

    private static Component text(String legacy) {
        return LegacyComponentSerializer.legacySection().deserialize(MenuManager.tr(legacy)).decoration(TextDecoration.ITALIC, false);
    }

    public static ItemStack make(Material material, String name, String... lore) {
        return make(material, 1, name, List.of(lore));
    }

    public static ItemStack make(Material material, int amount, String name, List<String> lore) {
        ItemStack item = new ItemStack(material, Math.max(1, Math.min(64, amount)));
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.displayName(text(name));
        if (!lore.isEmpty()) {
            List<Component> lines = new ArrayList<>();
            for (String line : lore) lines.add(text(line));
            meta.lore(lines);
        }
        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack filler() {
        return make(Material.GRAY_STAINED_GLASS_PANE, " ");
    }
}
