package com.mcserver.discordbot.game.custom;

import org.bukkit.configuration.ConfigurationSection;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/** One menu from {@code custom/menus.yml}. Slots count from 1, left to right and top to bottom. */
public record MenuDef(String id, String title, int rows, String permission, Map<Integer, Item> items) {

    /**
     * @param conditions the item is only shown to players for whom these hold
     * @param close      whether a click closes the menu
     */
    public record Item(int slot, String icon, int amount, String name, List<String> lore, List<Condition> conditions, List<Step> steps, boolean close, long cooldown, boolean once) { }

    static final Trigger.Scope SCOPE = Trigger.parse("join").scope();

    public static MenuDef parse(String id, ConfigurationSection s, Predicate<String> isItem) {
        int rows = Fields.number(s, "rows", 3, 1, 6);
        Map<Integer, Item> items = new TreeMap<>();
        ConfigurationSection all = s.getConfigurationSection("items");
        if (all != null) {
            for (String key : all.getKeys(false)) {
                try {
                    ConfigurationSection i = all.getConfigurationSection(key);
                    if (i == null || !key.matches("\\d{1,2}") || Integer.parseInt(key) < 1 || Integer.parseInt(key) > rows * 9) {
                        throw new IllegalArgumentException("use a number from 1 to " + rows * 9);
                    }
                    items.put(Integer.parseInt(key), item(Integer.parseInt(key), i, isItem));
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("slot " + key + ": " + e.getMessage());
                }
            }
        }
        return new MenuDef(id, s.getString("title", id), rows, s.getString("permission", "").strip(), java.util.Collections.unmodifiableMap(items));
    }

    private static Item item(int slot, ConfigurationSection s, Predicate<String> isItem) {
        String icon = s.getString("icon", "STONE").strip().toUpperCase(java.util.Locale.ROOT);
        if (!isItem.test(icon)) throw new IllegalArgumentException("\"" + icon + "\" is not an item of this Minecraft version");
        String name = s.getString("name", " ");
        List<String> lore = Fields.lines(s, "lore");
        for (String line : List.of(name, String.join(" ", lore))) {
            for (String p : Template.names(line)) if (!SCOPE.names().contains(p)) throw new IllegalArgumentException("{" + p + "} is not known here");
        }
        return new Item(slot, icon, Fields.number(s, "amount", 1, 1, 64), name, lore, Condition.parseAll(Fields.lines(s, "if")), Step.parseAll(Fields.lines(s, "do"), SCOPE, isItem),
                s.getBoolean("close", true), Fields.duration(s, "cooldown", 0), s.getBoolean("once", false));
    }
}
