package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.game.util.Durations;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** What starts a rule: something that happens, or a {@link Schedule}. Pure. */
public record Trigger(Kind kind, String text, long number, Schedule schedule, String raw) {

    private enum Arg { NONE, TEXT, OPTIONAL, NUMBER, DURATION }

    public enum Kind {
        JOIN("join", Arg.NONE, true, false, "a player joins"),
        FIRST_JOIN("first-join", Arg.NONE, true, true, "a player joins for the first time"),
        QUIT("quit", Arg.NONE, true, false, "a player leaves the server"),
        DEATH("death", Arg.NONE, true, false, "a player dies", "killer"),
        KILL("kill", Arg.NONE, true, false, "a player kills another player", "victim"),
        CHAT("chat", Arg.TEXT, true, false, "a player writes these words in chat: chat how do i join", "message"),
        LEVEL("level", Arg.NUMBER, true, true, "a player reaches an XP level: level 30"),
        PLAYTIME("playtime", Arg.DURATION, true, true, "a player has played this long in all: playtime 10h"),
        WORLD("world", Arg.TEXT, true, false, "a player enters a world: world world_nether", "from"),
        RANK_CHANGE("rank-change", Arg.OPTIONAL, true, false, "a player's rank from ranks.yml changes, or changes to one rank: rank-change vip", "old_rank"),
        ACHIEVEMENT("achievement", Arg.OPTIONAL, true, false, "a player unlocks an achievement", "achievement"),
        LINK("link", Arg.NONE, true, true, "a player links their Discord account"),
        REPORT("report", Arg.NONE, true, false, "a player sends a /report", "target", "reason"),
        MATCH_WIN("match-win", Arg.OPTIONAL, true, false, "a player wins an arena match, or a match of one game: match-win duel", "game"),
        EVENT_START("event-start", Arg.OPTIONAL, false, false, "a server event starts, or one type: event-start boss", "event", "type"),
        EVENT_END("event-end", Arg.OPTIONAL, false, false, "a server event ends with a result", "event", "type", "result"),
        PLAYERS("players", Arg.NUMBER, false, false, "this many players are online: players 20"),
        SERVER_START("server-start", Arg.NONE, false, false, "the server has started"),
        SERVER_CRASH("server-crash", Arg.NONE, false, false, "the server is back after it stopped without a proper shutdown", "downtime"),
        SCHEDULE("schedule", Arg.NONE, false, false, Schedule.HELP);

        public final String id;
        private final Arg arg;
        /** Whether it is about one player. */
        public final boolean player;
        /** Whether it runs once per player unless the rule says otherwise. */
        public final boolean once;
        public final String help;
        public final Set<String> values;

        Kind(String id, Arg arg, boolean player, boolean once, String help, String... values) {
            this.id = id;
            this.arg = arg;
            this.player = player;
            this.once = once;
            this.help = help;
            this.values = Set.of(values);
        }

        public static Kind find(String id) {
            for (Kind k : values()) if (k != SCHEDULE && k.id.equals(id)) return k;
            return null;
        }
    }

    public static Trigger parse(String line) {
        String raw = line == null ? "" : line.strip().replaceAll("\\s+", " ");
        if (raw.isEmpty()) throw new IllegalArgumentException("it has no \"when\"");
        Schedule schedule = Schedule.parse(raw);
        if (schedule != null) return new Trigger(Kind.SCHEDULE, "", 0, schedule, raw);
        String[] w = raw.split(" ", 2);
        Kind kind = Kind.find(w[0].toLowerCase(Locale.ROOT));
        if (kind == null) throw new IllegalArgumentException("nothing is called \"" + w[0] + "\". /automation help when lists what can start a rule");
        String arg = w.length > 1 ? w[1] : "";
        long number = 0;
        boolean good = switch (kind.arg) {
            case NONE -> arg.isEmpty();
            case TEXT -> !arg.isEmpty();
            case OPTIONAL -> true;
            case NUMBER -> arg.matches("[1-9]\\d{0,5}");
            case DURATION -> arg.matches("\\d{1,6}[a-zA-Z]") && Durations.parseSeconds(arg).orElse(0) > 0;
        };
        if (!good) throw new IllegalArgumentException("\"" + raw + "\" does not fit. " + kind.id + ": " + kind.help);
        if (kind.arg == Arg.NUMBER) number = Long.parseLong(arg);
        if (kind.arg == Arg.DURATION) number = Durations.parseSeconds(arg).orElse(0);
        return new Trigger(kind, arg, number, null, raw);
    }

    /** For triggers with an optional or required word: true when it is left out or is the same. */
    public boolean about(String what) {
        return text.isEmpty() || text.equalsIgnoreCase(what);
    }

    /** The placeholders a rule with this trigger may use. */
    public Scope scope() {
        Set<String> names = new HashSet<>(Template.GENERAL);
        names.addAll(Template.PLAYER);
        names.addAll(kind.values);
        return new Scope(kind.player, kind == Kind.QUIT, names);
    }

    /**
     * What a script can count on.
     *
     * @param player whether it is about one player; otherwise steps for a player are done for everyone online
     * @param gone   whether that player has already left
     */
    public record Scope(boolean player, boolean gone, Set<String> names) { }
}
