package com.mcserver.discordbot.support;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The server rules as an ordered list: parsing the stored text, editing, and cutting the list into
 * pages that fit a Discord embed. A rule is never cut or split: one that is too long, a repeat, or
 * beyond the limit is refused with its number, and what was refused stays out of the list.
 */
public final class RulesDoc {

    public static final int RULE_MAX = 300;
    public static final int RULES_MAX = 25;
    /** Discord allows 4096 in an embed description; the margin leaves room for a heading. */
    public static final int PAGE_MAX = 3500;

    private static final Pattern BULLET = Pattern.compile("^(?:\\d{1,3}\\s*[.):]|[-*\u2022])\\s*");

    private RulesDoc() { }

    public record Parsed(List<String> rules, List<String> problems) { }

    public record Change(List<String> rules, String error) {
        public boolean ok() { return error == null; }
    }

    /** One rule per line. A leading number ("1.", "2)") or bullet is dropped; blank lines are skipped. */
    public static Parsed parse(String stored) {
        List<String> rules = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (stored == null) return new Parsed(rules, problems);
        int line = 0;
        for (String raw : stored.replace("\r\n", "\n").replace('\r', '\n').split("\n")) {
            String text = BULLET.matcher(raw.strip()).replaceFirst("").strip();
            if (text.isEmpty()) continue;
            line++;
            String error = reject(rules, text);
            if (error != null) problems.add("Rule " + line + ": " + error);
            else rules.add(text);
        }
        return new Parsed(rules, problems);
    }

    /** The text to store: one rule per line. {@code parse(store(x))} gives {@code x} back. */
    public static String store(List<String> rules) {
        return String.join("\n", rules);
    }

    public static Change add(List<String> rules, String text) {
        String t = text == null ? "" : text.strip();
        String error = reject(rules, t);
        if (error != null) return new Change(rules, error);
        List<String> next = new ArrayList<>(rules);
        next.add(t);
        return new Change(List.copyOf(next), null);
    }

    /** Replaces rule {@code number} (1-based). */
    public static Change edit(List<String> rules, int number, String text) {
        if (number < 1 || number > rules.size()) return new Change(rules, noRule(number, rules.size()));
        List<String> others = new ArrayList<>(rules);
        others.remove(number - 1);
        String t = text == null ? "" : text.strip();
        String error = reject(others, t);
        if (error != null) return new Change(rules, error);
        List<String> next = new ArrayList<>(rules);
        next.set(number - 1, t);
        return new Change(List.copyOf(next), null);
    }

    /** Removes rule {@code number} (1-based); the rules after it move up. */
    public static Change remove(List<String> rules, int number) {
        if (number < 1 || number > rules.size()) return new Change(rules, noRule(number, rules.size()));
        List<String> next = new ArrayList<>(rules);
        next.remove(number - 1);
        return new Change(List.copyOf(next), null);
    }

    /**
     * Pages of embed text, each at most {@link #PAGE_MAX} characters, rules numbered from 1 across
     * pages, every rule whole. No rules gives no pages.
     */
    public static List<String> pages(List<String> rules) {
        List<String> pages = new ArrayList<>();
        StringBuilder page = new StringBuilder();
        for (int i = 0; i < rules.size(); i++) {
            String entry = "**" + (i + 1) + ".** " + rules.get(i);
            if (page.length() > 0 && page.length() + 2 + entry.length() > PAGE_MAX) {
                pages.add(page.toString());
                page.setLength(0);
            }
            if (page.length() > 0) page.append("\n\n");
            page.append(entry);
        }
        if (page.length() > 0) pages.add(page.toString());
        return pages;
    }

    private static String reject(List<String> existing, String text) {
        if (text.isEmpty()) return "the rule is empty.";
        int length = text.codePointCount(0, text.length());
        if (length > RULE_MAX) return "it is " + length + " characters; the limit is " + RULE_MAX + ".";
        if (existing.size() >= RULES_MAX) return "there are already " + RULES_MAX + " rules, the most allowed.";
        String lower = text.toLowerCase(Locale.ROOT);
        for (String other : existing) {
            if (other.toLowerCase(Locale.ROOT).equals(lower)) return "it repeats an earlier rule.";
        }
        return null;
    }

    private static String noRule(int number, int size) {
        return size == 0 ? "There are no rules yet."
                : "There is no rule " + number + ". Pick a number from 1 to " + size + ".";
    }
}
