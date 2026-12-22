package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.bridge.BridgeFormat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Text with {@code {placeholders}}. A value is put in once and is never read again, so what a player typed cannot add
 * colours, placeholders or Discord formatting. Pure.
 */
public final class Template {

    /** Known for every script. */
    public static final Set<String> GENERAL = Set.of("online", "max", "time", "date");
    /** Known when a script is about a player, or runs once per player. */
    public static final Set<String> PLAYER = Set.of("player", "uuid", "world", "level", "balance", "rank", "playtime");
    /** Values that can hold any text. They never go into a console command. */
    public static final Set<String> FREE_TEXT = Set.of("args", "reason", "message", "event", "result", "achievement", "balance", "playtime", "downtime");

    private static final Pattern NAME = Pattern.compile("\\{([a-z][a-z0-9_]*)}");
    private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9_.][A-Za-z0-9_.:-]{0,63}");

    private Template() { }

    public static List<String> names(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = NAME.matcher(text);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    public static boolean usesPlayer(String text) {
        return names(text).stream().anyMatch(PLAYER::contains);
    }

    private static String fill(String text, Map<String, String> values, UnaryOperator<String> clean) {
        return NAME.matcher(text).replaceAll(m -> {
            String v = values.get(m.group(1));
            return Matcher.quoteReplacement(v == null ? "" : clean.apply(v));
        });
    }

    /** For Minecraft chat: {@code &a} colours in the template work, those in values do not. */
    public static String chat(String text, Map<String, String> values) {
        return fill(colours(text), values, v -> v.replace("§", ""));
    }

    public static String colours(String text) {
        return text.replaceAll("&([0-9a-fk-orA-FK-OR])", "§$1");
    }

    /** For Discord: the template may use Markdown, the values are shown as they are. */
    public static String discord(String text, Map<String, String> values) {
        return fill(text, values, v -> BridgeFormat.escapeMarkdown(BridgeFormat.stripLegacyCodes(v)));
    }

    /** For a command the player runs: they could type the same thing. */
    public static String command(String text, Map<String, String> values) {
        return fill(text, values, v -> v.replaceAll("[\\p{Cntrl}§]", " ")).strip();
    }

    /** For a console command: every value must be one plain word, so no selector or extra argument gets in. */
    public static String console(String text, Map<String, String> values) {
        for (String name : names(text)) {
            String v = values.getOrDefault(name, "");
            if (!SAFE.matcher(v).matches()) {
                throw new IllegalArgumentException("{" + name + "} is " + (v.isEmpty() ? "empty" : "not a plain word") + ", so the console command was not run");
            }
        }
        return fill(text, values, v -> v).strip();
    }
}
