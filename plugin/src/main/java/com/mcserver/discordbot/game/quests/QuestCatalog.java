package com.mcserver.discordbot.game.quests;

import com.mcserver.discordbot.game.jobs.JobCatalog;
import com.mcserver.discordbot.game.util.Money;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Random;
import java.util.UUID;

/**
 * The daily quest pool from {@code gameplay.quests.pool}: one line per quest,
 * {@code <id> <BREAK|KILL|FISH> <target> <count> <money> <season xp>}. Each player gets {@code quests.per-day} of them,
 * picked the same way all day (seeded by player and day), so re-logging does not reroll. Pure.
 */
public final class QuestCatalog {

    public record Quest(String id, JobCatalog.Action action, String target, long count, long cents, long seasonXp) {
        public String describe() {
            String what = target.equals("ANY") ? (action == JobCatalog.Action.FISH ? "fish" : "anything")
                    : target.toLowerCase(Locale.ROOT).replace("*", "any ").replace("_", " ").trim();
            return switch (action) {
                case BREAK -> "Break " + count + " " + what;
                case KILL -> "Kill " + count + " " + what;
                case FISH -> "Catch " + count + " " + what;
            };
        }
    }

    public record Parsed(List<Quest> quests, List<String> errors) { }

    private QuestCatalog() { }

    public static Parsed parse(List<?> lines) {
        Map<String, Quest> quests = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        if (lines != null) {
            for (Object raw : lines) {
                String line = raw == null ? "" : raw.toString().trim();
                if (line.isEmpty()) continue;
                String[] w = line.split("\\s+");
                if (w.length != 6) {
                    errors.add("\"" + line + "\": expected <id> <BREAK|KILL|FISH> <target> <count> <money> <season xp>");
                    continue;
                }
                String id = w[0].toLowerCase(Locale.ROOT);
                JobCatalog.Action action;
                try {
                    action = JobCatalog.Action.valueOf(w[1].toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    errors.add("\"" + line + "\": unknown action " + w[1]);
                    continue;
                }
                long count = num(w[3]);
                long xp = w[5].equals("0") ? 0 : num(w[5]);
                OptionalLong cents = w[4].equals("0") ? OptionalLong.of(0) : Money.parse(w[4]);
                if (!id.matches("[a-z0-9_-]{1,32}") || count < 1 || xp < 0 || cents.isEmpty()) {
                    errors.add("\"" + line + "\": bad id, count, money or xp");
                    continue;
                }
                if (quests.containsKey(id)) {
                    errors.add("\"" + line + "\": quest " + id + " is listed twice");
                    continue;
                }
                quests.put(id, new Quest(id, action, w[2].toUpperCase(Locale.ROOT), count, cents.getAsLong(), xp));
            }
        }
        return new Parsed(List.copyOf(quests.values()), errors);
    }

    private static long num(String raw) {
        try {
            long n = Long.parseLong(raw);
            return n < 0 || n > 1_000_000 ? -1 : n;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** The quests {@code player} has on {@code day}: a stable pick of {@code perDay} from the pool. */
    public static List<Quest> assign(List<Quest> pool, UUID player, long day, int perDay) {
        List<Quest> shuffled = new ArrayList<>(pool);
        shuffled.sort(Comparator.comparing(Quest::id));
        java.util.Collections.shuffle(shuffled, new Random(player.getMostSignificantBits() ^ player.getLeastSignificantBits() ^ (day * 0x9E3779B97F4A7C15L)));
        return List.copyOf(shuffled.subList(0, Math.max(0, Math.min(perDay, shuffled.size()))));
    }
}
