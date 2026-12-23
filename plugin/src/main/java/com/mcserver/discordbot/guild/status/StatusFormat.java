package com.mcserver.discordbot.guild.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Pure helpers for status boards and counter channels. */
public final class StatusFormat {

    /** Discord allows two channel renames per ten minutes, so counters never refresh faster. */
    public static final long COUNTER_MIN_SECONDS = 600;
    public static final int MAX_COUNTERS = 5;

    public record Counter(String channelId, String template) { }

    private StatusFormat() { }

    /** Fills {@code {members}}, {@code {humans}}, {@code {bots}}, {@code {boosts}}, {@code {online}} and {@code {max}}. */
    public static String render(String template, Map<String, String> values) {
        String out = template;
        for (Map.Entry<String, String> e : values.entrySet()) out = out.replace("{" + e.getKey() + "}", e.getValue());
        out = out.replace('\n', ' ').trim();
        if (out.isEmpty()) out = "-";
        return out.length() > 100 ? out.substring(0, 100) : out;
    }

    /** Counters kept as {@code channelId=template;channelId=template}. */
    public static List<Counter> parse(String raw) {
        List<Counter> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) return out;
        for (String part : raw.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            out.add(new Counter(part.substring(0, eq), part.substring(eq + 1)));
        }
        return out;
    }

    public static String format(List<Counter> counters) {
        List<String> parts = new ArrayList<>();
        for (Counter c : counters) parts.add(c.channelId() + "=" + c.template().replace(";", ",").replace("=", "-"));
        return String.join(";", parts);
    }

    /** True when enough time passed since {@code last} for a refresh every {@code periodSeconds}. */
    public static boolean due(long last, long now, long periodSeconds) {
        return now - last >= periodSeconds;
    }
}
