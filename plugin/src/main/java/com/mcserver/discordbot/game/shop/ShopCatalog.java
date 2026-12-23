package com.mcserver.discordbot.game.shop;

import com.mcserver.discordbot.game.util.Money;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.function.Predicate;

/**
 * Pure parsing and pricing for the server shop. An item line in {@code gameplay.shop.items} reads
 * {@code MATERIAL <buy price> <sell price>}, where a price of {@code 0} or {@code -} means "not offered".
 */
public final class ShopCatalog {

    /** Prices are cents per single item; 0 = not offered that way. */
    public record Item(String material, long buyCents, long sellCents) {
        public boolean buyable() { return buyCents > 0; }
        public boolean sellable() { return sellCents > 0; }
    }

    public record Parsed(List<Item> items, List<String> errors) { }

    private ShopCatalog() { }

    /**
     * @param isItem tells whether a material name (upper case) is a real, obtainable item
     */
    public static Parsed parse(List<?> lines, Predicate<String> isItem) {
        Map<String, Item> items = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        if (lines == null) return new Parsed(List.of(), errors);
        for (Object raw : lines) {
            String line = raw == null ? "" : raw.toString().trim();
            if (line.isEmpty()) continue;
            String[] parts = line.split("\\s+");
            if (parts.length != 3) {
                errors.add("\"" + line + "\": expected MATERIAL <buy> <sell>");
                continue;
            }
            String material = parts[0].toUpperCase(Locale.ROOT);
            if (!isItem.test(material)) {
                errors.add("\"" + line + "\": " + parts[0] + " is not an item");
                continue;
            }
            long buy = price(parts[1]);
            long sell = price(parts[2]);
            if (buy < 0 || sell < 0) {
                errors.add("\"" + line + "\": prices must be amounts like 10, 2.50 or 0");
                continue;
            }
            if (buy == 0 && sell == 0) {
                errors.add("\"" + line + "\": neither bought nor sold");
                continue;
            }
            if (buy > 0 && sell > buy) {
                // Selling for more than the shop asks would print money by buying and selling in a loop.
                errors.add("\"" + line + "\": sell price is above the buy price");
                continue;
            }
            if (items.containsKey(material)) {
                errors.add("\"" + line + "\": " + material + " is listed twice; the first line is used");
                continue;
            }
            items.put(material, new Item(material, buy, sell));
        }
        return new Parsed(List.copyOf(items.values()), errors);
    }

    /** Cents, 0 for "not offered", -1 for nonsense. */
    static long price(String raw) {
        String t = raw.trim();
        if (t.equals("-") || t.matches("0+(\\.0+)?")) return 0;
        OptionalLong parsed = Money.parse(t);
        return parsed.isPresent() ? parsed.getAsLong() : -1;
    }

    /** Total for {@code amount} items, or -1 on overflow. */
    public static long total(long unitCents, int amount) {
        if (amount <= 0 || unitCents <= 0) return 0;
        if (unitCents > Money.MAX_CENTS / amount) return -1;
        return unitCents * amount;
    }

    /** The tax kept by the server from a sale of {@code grossCents}, rounded down. */
    public static long tax(long grossCents, long percent) {
        long p = Math.max(0, Math.min(100, percent));
        return Math.max(0, grossCents) * p / 100; // at most MAX_CENTS * 100, far below Long.MAX_VALUE
    }
}
