package com.mcserver.discordbot.game.roleplay;

import java.util.function.IntUnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Character names and dice. Pure. */
public final class RoleplayRules {

    public record Dice(int count, int sides) {
        @Override
        public String toString() {
            return count + "d" + sides;
        }
    }

    private static final Pattern NAME = Pattern.compile("\\p{L}[\\p{L}' -]{1,22}\\p{L}");
    private static final Pattern DICE = Pattern.compile("(\\d{0,3})[dD](\\d{1,5})");

    private RoleplayRules() { }

    /** 3 to 24 letters, spaces, apostrophes and hyphens, with no doubled separators. */
    public static boolean validName(String name) {
        return name != null && NAME.matcher(name).matches() && !name.matches(".*[' -]{2}.*");
    }

    /** {@code d20}, {@code 2d6} or a plain number of sides; null when unreadable or out of range (1-20 dice, 2-1000 sides). */
    public static Dice dice(String raw) {
        if (raw == null || raw.isBlank()) return new Dice(1, 6);
        Matcher m = DICE.matcher(raw.matches("\\d{1,5}") ? "d" + raw : raw);
        if (!m.matches()) return null;
        int count = m.group(1).isEmpty() ? 1 : Integer.parseInt(m.group(1));
        int sides = Integer.parseInt(m.group(2));
        return count < 1 || count > 20 || sides < 2 || sides > 1000 ? null : new Dice(count, sides);
    }

    /** Rolls with {@code random}, which returns 0 to n-1 for n. */
    public static int[] roll(Dice dice, IntUnaryOperator random) {
        int[] out = new int[dice.count()];
        for (int i = 0; i < out.length; i++) out[i] = random.applyAsInt(dice.sides()) + 1;
        return out;
    }

    /** Player text without colour codes and control characters, at most {@code max} long. */
    public static String clean(String text, int max) {
        String out = text.replaceAll("§.?", "").replaceAll("\\p{Cntrl}", " ").strip();
        return out.length() > max ? out.substring(0, max).strip() : out;
    }
}
