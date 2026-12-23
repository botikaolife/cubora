package com.mcserver.discordbot.game.gameevent;

import com.mcserver.discordbot.game.progress.RewardSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** One planned, running or finished event with everyone in it. Pure; changed on the main thread only. */
public final class GameEvent {

    public enum Status { SCHEDULED, RUNNING, DONE, CANCELLED }

    public enum Repeat { NONE, DAILY, WEEKLY }

    public static final class Entry {
        public final String name;
        public long score;
        /** The score changed since it was last stored. */
        boolean changed;

        public Entry(String name, long score) {
            this.name = name;
            this.score = score;
        }
    }

    /** A reward for a place; place 0 is for everyone who took part. */
    public record Prize(int place, RewardSpec reward) {
        String write() {
            return place + " " + reward.type() + (reward.target().isEmpty() ? "" : " " + reward.target()) + " "
                    + (reward.type() == RewardSpec.Type.MONEY ? java.math.BigDecimal.valueOf(reward.amount(), 2).toPlainString() : reward.amount());
        }

        static Prize read(String line, Predicate<String> isItem) {
            String[] words = line.split(" ");
            RewardSpec r = RewardSpec.parse(words, 1, isItem);
            return r == null ? null : new Prize(Integer.parseInt(words[0]), r);
        }
    }

    public final long id;
    public final EventType type;
    public String title;
    public Status status = Status.SCHEDULED;
    /** Epoch seconds. */
    public long startsAt;
    public int minutes;
    public Repeat repeat = Repeat.NONE;
    public final Map<String, String> options;
    public final List<Prize> prizes = new ArrayList<>();
    public String result = "";
    public long endedAt;
    public final String createdBy;
    public final Map<UUID, Entry> entries = new LinkedHashMap<>();

    public GameEvent(long id, EventType type, String title, long startsAt, String createdBy) {
        this.id = id;
        this.type = type;
        this.title = title;
        this.startsAt = startsAt;
        this.createdBy = createdBy;
        this.minutes = type.minutes;
        this.options = type.freshOptions();
    }

    public long endsAt() {
        return startsAt + minutes * 60L;
    }

    public String option(String key) {
        return options.getOrDefault(key, type.defaults.getOrDefault(key, ""));
    }

    public int number(String key) {
        return Integer.parseInt(option(key));
    }

    public Entry entry(UUID player, String name) {
        return entries.computeIfAbsent(player, u -> {
            Entry e = new Entry(name, 0);
            e.changed = true;
            return e;
        });
    }

    public void score(UUID player, String name, long points) {
        Entry e = entry(player, name);
        e.score += points;
        e.changed = true;
    }

    /** What a community goal asks for. */
    public String goal() {
        String what = option("what").equals("any") ? switch (option("do")) {
            case "mine" -> "blocks";
            case "kill" -> "monsters";
            default -> "fish";
        } : option("what").replace('_', ' ');
        return (option("do").equals("fish") ? "catch " : option("do") + " ") + option("amount") + " " + what;
    }

    public long total() {
        long sum = 0;
        for (Entry e : entries.values()) sum += e.score;
        return sum;
    }

    /** Everyone with a score, best first; the same score shares a place. */
    public List<List<UUID>> ranking() {
        List<Map.Entry<UUID, Entry>> sorted = new ArrayList<>(entries.entrySet());
        sorted.removeIf(e -> e.getValue().score <= 0);
        sorted.sort((a, b) -> Long.compare(b.getValue().score, a.getValue().score));
        List<List<UUID>> out = new ArrayList<>();
        long last = -1;
        for (Map.Entry<UUID, Entry> e : sorted) {
            if (e.getValue().score != last) out.add(new ArrayList<>());
            last = e.getValue().score;
            out.get(out.size() - 1).add(e.getKey());
        }
        return out;
    }

    /** The settings and rewards alone, for the database thread while this event goes on. */
    GameEvent copyPlan() {
        GameEvent c = new GameEvent(id, type, title, startsAt, createdBy);
        c.minutes = minutes;
        c.repeat = repeat;
        c.options.putAll(options);
        c.prizes.addAll(prizes);
        return c;
    }

    // ---- text for the database

    String writeOptions() {
        StringBuilder sb = new StringBuilder();
        options.forEach((k, v) -> sb.append(k).append('=').append(v).append('\n'));
        return sb.toString();
    }

    void readOptions(String text) {
        for (String line : text.split("\n")) {
            int eq = line.indexOf('=');
            if (eq > 0) options.put(line.substring(0, eq), line.substring(eq + 1));
        }
    }

    String writePrizes() {
        return String.join("\n", prizes.stream().map(Prize::write).toList());
    }

    void readPrizes(String text, Predicate<String> isItem) {
        for (String line : text.split("\n")) {
            Prize p = line.isBlank() ? null : Prize.read(line, isItem);
            if (p != null) prizes.add(p);
        }
    }

    static Repeat repeat(String text) {
        for (Repeat r : Repeat.values()) if (r.name().toLowerCase(Locale.ROOT).equals(text)) return r;
        return null;
    }
}
