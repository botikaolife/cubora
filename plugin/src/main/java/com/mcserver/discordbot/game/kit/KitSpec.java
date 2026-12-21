package com.mcserver.discordbot.game.kit;

import com.mcserver.discordbot.game.rank.Rank;
import com.mcserver.discordbot.game.rank.RankSet;
import com.mcserver.discordbot.game.util.Durations;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Pure checks for one {@code kits.yml} entry (no Bukkit types, so they can be unit tested). Every method throws
 * {@link IllegalArgumentException} with a message an admin can act on; {@code KitManager} skips the kit and logs it.
 */
public final class KitSpec {

    /** A price above this is a typo, not a price. */
    public static final double MAX_PRICE = 1_000_000_000_000.0;
    private static final double MAX_SECONDS = 1_000_000_000_000.0;

    /** An item written as {@code MATERIAL amount}; the material name is not looked up here. */
    public record ItemLine(String material, int amount) { }

    private KitSpec() { }

    public static void checkId(String id) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,24}")) {
            throw new IllegalArgumentException("kit names may use letters, numbers, - and _ (1 to 24 characters)");
        }
    }

    /** {@code once}, {@code none}, a time such as {@code 24h}, or a whole number of seconds. YAML's {@code no}/{@code false} count as none. */
    public static long cooldown(Object raw) {
        String hint = "is not 'once', 'none' or a time like 24h";
        if (raw == null) return 0;
        if (raw instanceof Boolean b) {
            if (!b) return 0;
            throw new IllegalArgumentException("cooldown 'true' " + hint);
        }
        if (raw instanceof Number n) {
            double d = n.doubleValue();
            if (Double.isNaN(d) || d != Math.rint(d) || d < 0 || d > MAX_SECONDS) {
                throw new IllegalArgumentException("cooldown '" + raw + "' " + hint);
            }
            return n.longValue();
        }
        String text = String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
        if (text.equals("once")) return KitCooldown.ONCE;
        if (text.equals("none") || text.equals("no") || text.equals("0")) return 0;
        OptionalLong parsed = Durations.parseSeconds(text);
        if (parsed.isEmpty()) throw new IllegalArgumentException("cooldown '" + raw + "' " + hint);
        return parsed.getAsLong();
    }


    /**
     * The optional {@code rank:} of a kit: the lowest rank allowed to claim it. Returns the rank's name as written in
     * {@code ranks.yml}, or null when the kit has no rank requirement. A rank that {@code ranks.yml} does not define
     * (a typo, a rank that was skipped, or no ranks at all) is an error, so the kit is skipped and named instead of
     * being claimable by everyone or by no one without a word.
     */
    public static String rank(Object raw, RankSet ranks) {
        if (raw == null) return null;
        if (raw instanceof Boolean || raw instanceof java.util.Collection<?> || raw instanceof java.util.Map<?, ?>) {
            throw new IllegalArgumentException("rank '" + raw + "' must be the name of a rank from ranks.yml");
        }
        String name = String.valueOf(raw).trim();
        if (name.isEmpty()) throw new IllegalArgumentException("rank is empty (write a rank name from ranks.yml, or leave 'rank' out)");
        Optional<Rank> found = ranks.find(name);
        if (found.isEmpty()) {
            String known = ranks.ranks().isEmpty()
                    ? "ranks.yml has no ranks"
                    : "ranks.yml has: " + String.join(", ", ranks.ranks().stream().map(Rank::id).toList());
            throw new IllegalArgumentException("rank '" + name + "' is not a rank in ranks.yml (" + known + ")");
        }
        return found.get().id();
    }

    /**
     * Whether a player in {@code mine} (empty = no rank) may claim a kit that needs {@code required} (null = no
     * requirement). The rule is "this rank or higher", by weight. If the required rank has since disappeared from
     * {@code ranks.yml} (ranks reloaded on their own) the answer is no: a kit never opens up because a rank vanished.
     */
    public static boolean rankAllows(RankSet ranks, Optional<Rank> mine, String required) {
        if (required == null) return true;
        Optional<Rank> need = ranks.find(required);
        if (need.isEmpty() || mine.isEmpty()) return false;
        return mine.get().weight() >= need.get().weight();
    }

    /** A missing price is free. Negative, not-a-number, infinite, absurd or non-numeric prices are refused instead of becoming free. */
    public static double price(Object raw) {
        if (raw == null) return 0;
        if (!(raw instanceof Number n)) throw new IllegalArgumentException("price '" + raw + "' is not a number");
        double d = n.doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d) || d < 0 || d > MAX_PRICE) {
            throw new IllegalArgumentException("price '" + raw + "' must be a number from 0 to " + (long) MAX_PRICE);
        }
        return d;
    }

    /** Price in whole cents, the unit the economy stores. */
    public static long cents(double price) {
        return Math.round(price * 100);
    }

    /** {@code "DIAMOND_SWORD"} or {@code "COOKED_BEEF 16"}. Zero, negative, fractional or extra words are errors. */
    public static ItemLine itemLine(String text) {
        String trimmed = text == null ? "" : text.trim();
        if (trimmed.isEmpty()) throw new IllegalArgumentException("an item line is empty");
        String[] parts = trimmed.split("\\s+");
        if (parts.length > 2) throw new IllegalArgumentException("'" + trimmed + "' should look like 'MATERIAL amount'");
        return new ItemLine(parts[0], parts.length == 2 ? wholeAmount(parts[1]) : 1);
    }

    /** The {@code amount:} of an item written as a map: missing means 1. */
    public static int amount(Object raw) {
        if (raw == null) return 1;
        if (raw instanceof Number n) {
            double d = n.doubleValue();
            if (d != Math.rint(d) || d < 1 || d > Integer.MAX_VALUE) throw new IllegalArgumentException("amount '" + raw + "' must be a whole number from 1");
            return n.intValue();
        }
        if (raw instanceof String s) return wholeAmount(s.trim());
        throw new IllegalArgumentException("amount '" + raw + "' must be a whole number from 1");
    }

    private static int wholeAmount(String text) {
        try {
            int value = Integer.parseInt(text);
            if (value >= 1) return value;
        } catch (NumberFormatException ignored) {
            // falls through to the message
        }
        throw new IllegalArgumentException("amount '" + text + "' must be a whole number from 1");
    }

    /** Trims each command, drops blank ones and a leading slash (the console does not take one). */
    public static List<String> cleanCommands(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String line : raw) {
            if (line == null) continue;
            String text = line.trim();
            while (text.startsWith("/")) text = text.substring(1).trim();
            if (!text.isEmpty()) out.add(text);
        }
        return out;
    }

    public static String renderCommand(String template, String playerName) {
        return template.replace("%player%", playerName);
    }
}
