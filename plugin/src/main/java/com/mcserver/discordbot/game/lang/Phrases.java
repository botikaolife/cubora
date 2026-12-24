package com.mcserver.discordbot.game.lang;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The wording of one language: the built-in English text on the left, what is shown instead on the right. Parts that
 * change ({@code {1}}, {@code {2}}, ...) stand for names, numbers and the like. Because a finished sentence is looked
 * up, no call site needs a key, and a text without an entry simply stays English. Pure and immutable.
 */
public final class Phrases {

    public static final Phrases NONE = new Phrases(Map.of(), List.of());

    private static final Pattern SLOT = Pattern.compile("\\{([1-9])}");
    private static final Pattern COLOUR = Pattern.compile("&([0-9a-fk-orA-FK-OR])");
    /** An entry with parts must have this many letters of its own, or it would catch sentences it is not about. */
    private static final int MIN_LETTERS = 3;
    private static final int CACHE = 512;

    /** {@code literals} are the fixed pieces around the parts, one more than there are parts. */
    private record Shape(List<String> literals, List<Integer> slots, String translation, int letters) { }

    private final Map<String, String> exact;
    private final List<Shape> shapes;
    private final Map<String, String> seen = Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > CACHE;
        }
    });

    private Phrases(Map<String, String> exact, List<Shape> shapes) {
        this.exact = exact;
        this.shapes = shapes;
    }

    /** An entry that can't work is left out and reported. {@code &a} in a translation becomes a Minecraft colour. */
    public static Phrases of(Map<String, String> entries, Consumer<String> warn) {
        return of(entries, warn, true);
    }

    /** For places without Minecraft colours, such as Discord: {@code &} stays itself, and nothing is reported. */
    public static Phrases plain(Map<String, String> entries) {
        return of(entries, m -> { }, false);
    }

    private static Phrases of(Map<String, String> entries, Consumer<String> warn, boolean colours) {
        Map<String, String> exact = new HashMap<>();
        List<Shape> shapes = new ArrayList<>();
        for (Map.Entry<String, String> e : entries.entrySet()) {
            String problem = problem(e.getKey(), e.getValue());
            if (problem != null) {
                warn.accept("\"" + e.getKey() + "\": " + problem);
                continue;
            }
            String to = colours ? COLOUR.matcher(e.getValue()).replaceAll("\u00a7$1") : e.getValue();
            Shape shape = shape(e.getKey(), to);
            if (shape.slots.isEmpty()) exact.put(e.getKey(), to);
            else shapes.add(shape);
        }
        // The entry with the most text of its own is the one that was meant.
        shapes.sort((a, b) -> b.letters - a.letters);
        return new Phrases(Map.copyOf(exact), List.copyOf(shapes));
    }

    /** Why an entry can't be used, or null. */
    static String problem(String from, String to) {
        if (from.isBlank() || to == null || to.isBlank()) return "it is empty";
        Shape s = shape(from, to);
        if (s.slots.isEmpty()) return SLOT.matcher(to).find() ? "it uses a part that the English text does not have" : null;
        if (s.letters < MIN_LETTERS) return "the English text is too short to recognise";
        for (int i = 1; i < s.literals.size() - 1; i++) if (s.literals.get(i).isEmpty()) return "two parts need something between them";
        Matcher m = SLOT.matcher(to);
        while (m.find()) if (!s.slots.contains(Integer.parseInt(m.group(1)))) return "it uses " + m.group() + ", which the English text does not have";
        return null;
    }

    private static Shape shape(String from, String to) {
        List<String> literals = new ArrayList<>();
        List<Integer> slots = new ArrayList<>();
        Matcher m = SLOT.matcher(from);
        int at = 0;
        while (m.find()) {
            literals.add(from.substring(at, m.start()));
            slots.add(Integer.parseInt(m.group(1)));
            at = m.end();
        }
        literals.add(from.substring(at));
        int letters = 0;
        for (String l : literals) letters += (int) l.chars().filter(Character::isLetter).count();
        return new Shape(literals, slots, to, letters);
    }

    public int size() {
        return exact.size() + shapes.size();
    }

    /** What to show for a finished English text; the text itself when there is no entry for it. */
    public String translate(String text) {
        if (text == null || text.isBlank() || size() == 0) return text;
        String known = seen.get(text);
        if (known == null) {
            known = find(text);
            // Colours before the text are kept, so one entry serves a chat line and a coloured button.
            if (known == null) {
                int from = 0;
                while (from + 2 < text.length() && text.charAt(from) == '\u00a7') from += 2;
                String rest = from == 0 ? null : find(text.substring(from));
                known = rest == null ? text : text.substring(0, from) + rest;
            }
            seen.put(text, known);
        }
        return known;
    }

    private String find(String text) {
        String whole = exact.get(text);
        if (whole != null) return whole;
        for (Shape s : shapes) {
            Map<Integer, String> parts = match(s, text);
            if (parts != null) return fill(s.translation, parts);
        }
        return null;
    }

    private String fill(String translation, Map<Integer, String> parts) {
        Matcher m = SLOT.matcher(translation);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String part = parts.get(Integer.parseInt(m.group(1)));
            // A part can be a fixed word such as "on" that has an entry of its own.
            m.appendReplacement(sb, Matcher.quoteReplacement(exact.getOrDefault(part, part)));
        }
        return m.appendTail(sb).toString();
    }

    /** Finds each fixed piece as early as possible, which is enough to find any match and never slow. */
    private static Map<Integer, String> match(Shape s, String text) {
        String first = s.literals.get(0);
        String last = s.literals.get(s.literals.size() - 1);
        if (text.length() < first.length() + last.length() || !text.startsWith(first) || !text.endsWith(last)) return null;
        int end = text.length() - last.length();
        int at = first.length();
        Map<Integer, String> parts = new HashMap<>();
        for (int i = 0; i < s.slots.size(); i++) {
            int next = i == s.slots.size() - 1 ? end : text.indexOf(s.literals.get(i + 1), at);
            if (next < at || next > end) return null;
            parts.put(s.slots.get(i), text.substring(at, next));
            at = next + (i == s.slots.size() - 1 ? 0 : s.literals.get(i + 1).length());
        }
        return at <= end ? parts : null;
    }
}
