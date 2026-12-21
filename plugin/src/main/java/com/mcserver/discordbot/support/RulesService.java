package com.mcserver.discordbot.support;

import com.mcserver.discordbot.util.ConfigValidator;

import java.util.List;

/**
 * Reads and changes the server rules (key {@code rules-text}, one rule per line) through {@link RulesDoc}.
 * No Discord types, so it is unit tested. Every change is checked first and written only when it is accepted,
 * so a refused change leaves the stored rules exactly as they were.
 */
public final class RulesService {

    public static final String KEY = "rules-text";
    /** Where the setup wizard stores the rules channel (see {@code SetupService.RULES_CHANNEL_KEY}). */
    public static final String CHANNEL_KEY = "rules.channel-id";
    /** {@code set} takes every rule in one text, rules separated by this. */
    public static final String SEPARATOR = "|";

    public record Result(String message, boolean ok) { }

    /** One page of the rules for an embed: {@code text} is already numbered; {@code error} is set instead when there is none. */
    public record Page(String text, int number, int total, String error) {
        public boolean ok() { return error == null; }
    }

    private final SettingsAccess access;

    public RulesService(SettingsAccess access) {
        this.access = access;
    }

    public List<String> rules(String guildId) {
        return RulesDoc.parse(access.get(guildId, KEY)).rules();
    }

    /** Page {@code requested} (1-based; null or blank means the first) of the rules. */
    public Page page(String guildId, String requested) {
        List<String> pages = RulesDoc.pages(rules(guildId));
        if (pages.isEmpty()) return new Page(null, 0, 0, "This server has no rules yet.");
        Integer n = requested == null || requested.isBlank() ? Integer.valueOf(1) : number(requested);
        if (n == null || n < 1 || n > pages.size()) {
            return new Page(null, 0, pages.size(), pages.size() == 1
                    ? "There is only one page of rules."
                    : "There is no page " + requested.strip() + ". Pick a page from 1 to " + pages.size() + ".");
        }
        return new Page(pages.get(n - 1), n, pages.size(), null);
    }

    public Result add(String guildId, String text) {
        List<String> rules = rules(guildId);
        RulesDoc.Change change = RulesDoc.add(rules, text);
        if (!change.ok()) return new Result("Rule not added: " + change.error(), false);
        save(guildId, change.rules());
        return new Result("Added rule " + change.rules().size() + ".", true);
    }

    public Result edit(String guildId, String numberText, String text) {
        Integer n = number(numberText);
        if (n == null) return new Result("Give the rule number first, e.g. `rules edit 2 new text`.", false);
        RulesDoc.Change change = RulesDoc.edit(rules(guildId), n, text);
        if (!change.ok()) return new Result("Rule not changed: " + change.error(), false);
        save(guildId, change.rules());
        return new Result("Updated rule " + n + ".", true);
    }

    public Result remove(String guildId, String numberText) {
        Integer n = number(numberText);
        if (n == null) return new Result("Give the rule number, e.g. `rules remove 2`.", false);
        RulesDoc.Change change = RulesDoc.remove(rules(guildId), n);
        if (!change.ok()) return new Result("Rule not removed: " + change.error(), false);
        save(guildId, change.rules());
        return new Result("Removed rule " + n + (n <= change.rules().size() ? ". The rules after it moved up." : "."), true);
    }

    /** Replaces every rule. Rules are separated by {@code |}; if any is refused nothing is saved. */
    public Result set(String guildId, String raw) {
        String text = raw == null ? "" : raw.replace(SEPARATOR, "\n");
        RulesDoc.Parsed parsed = RulesDoc.parse(text);
        if (!parsed.problems().isEmpty()) {
            List<String> shown = parsed.problems().subList(0, Math.min(3, parsed.problems().size()));
            return new Result("Nothing was saved. " + String.join(" ", shown)
                    + (parsed.problems().size() > 3 ? " (and " + (parsed.problems().size() - 3) + " more)" : ""), false);
        }
        if (parsed.rules().isEmpty()) {
            return new Result("Give at least one rule, with rules separated by `" + SEPARATOR + "`.", false);
        }
        save(guildId, parsed.rules());
        return new Result("Saved " + parsed.rules().size() + (parsed.rules().size() == 1 ? " rule." : " rules."), true);
    }

    /** The rules channel the setup wizard or an admin stored, or "" when none (or an unusable id). */
    public String rulesChannelId(String guildId) {
        String raw = access.get(guildId, CHANNEL_KEY);
        if (raw == null || raw.isBlank()) return "";
        String id = raw.trim();
        return ConfigValidator.isValidOptionalId(id) ? id : "";
    }

    private void save(String guildId, List<String> rules) {
        if (rules.isEmpty()) access.remove(guildId, KEY);
        else access.set(guildId, KEY, RulesDoc.store(rules));
    }

    private static Integer number(String text) {
        if (text == null) return null;
        String t = text.strip();
        if (!t.matches("\\d{1,3}")) return null;
        return Integer.valueOf(t);
    }
}
