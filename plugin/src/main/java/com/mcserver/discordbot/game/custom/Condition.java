package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Money;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** One line under {@code if}, like {@code world world_nether} or {@code not permission vip.gift}. Pure. */
public record Condition(Kind kind, boolean not, String text, long number, String raw) {

    public enum Kind {
        PERMISSION(true, "the player has a permission: permission my.node"),
        WORLD(true, "the player is in one of these worlds: world world,world_nether"),
        RANK(true, "the player has one of these ranks from ranks.yml: rank vip,mvp"),
        GAMEMODE(true, "the player is in a game mode: gamemode survival"),
        LEVEL(true, "the player has at least this XP level: level 30"),
        PLAYTIME(true, "the player has played at least this long: playtime 10h"),
        BALANCE(true, "the player has at least this much money: balance 500"),
        PLAYERS(false, "at least this many players are online: players 5"),
        TIME(false, "it is between two times: time 18:00-22:00"),
        DAY(false, "it is one of these days: day sat,sun"),
        CHANCE(false, "this often, in percent: chance 25"),
        MODULE(false, "a MineCord module is running: module economy");

        /** Whether it asks something about a player. */
        public final boolean player;
        public final String help;

        Kind(boolean player, String help) {
            this.player = player;
            this.help = help;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The answers a condition needs. The player ones are only asked when there is a player. */
    public interface Facts {
        boolean permission(String node);
        String world();
        String rank();
        String gamemode();
        long level();
        long playtime();
        /** In cents; -1 when it is not known. */
        long balance();
        long online();
        LocalDateTime now();
        /** 0 to 99. */
        int roll();
        boolean module(String id);
    }

    public static Condition parse(String line) {
        String raw = line == null ? "" : line.strip().replaceAll("\\s+", " ");
        boolean not = raw.toLowerCase(Locale.ROOT).startsWith("not ");
        String[] w = (not ? raw.substring(4) : raw).split(" ", 2);
        Kind kind = null;
        for (Kind k : Kind.values()) if (k.id().equalsIgnoreCase(w[0])) kind = k;
        if (kind == null) throw new IllegalArgumentException("\"" + raw + "\" is not a condition. /automation help if lists them");
        String arg = w.length > 1 ? w[1].strip() : "";
        long number = 0;
        boolean good;
        switch (kind) {
            case LEVEL, PLAYERS -> {
                good = arg.matches("\\d{1,6}");
                if (good) number = Long.parseLong(arg);
            }
            case CHANCE -> {
                good = arg.matches("\\d{1,3}%?") && Integer.parseInt(arg.replace("%", "")) <= 100;
                if (good) number = Long.parseLong(arg.replace("%", ""));
            }
            case PLAYTIME -> {
                number = arg.matches("\\d{1,6}[a-zA-Z]") ? Durations.parseSeconds(arg).orElse(0) : 0;
                good = number > 0;
            }
            case BALANCE -> {
                number = Money.parse(arg).orElse(0);
                good = number > 0;
            }
            case TIME -> good = times(arg) != null;
            case DAY -> good = !arg.isEmpty() && !Schedule.days(arg).isEmpty();
            case GAMEMODE -> good = Set.of("survival", "creative", "adventure", "spectator").contains(arg.toLowerCase(Locale.ROOT));
            default -> good = !arg.isEmpty() && (kind == Kind.WORLD || !arg.contains(" "));
        }
        if (!good) throw new IllegalArgumentException("\"" + raw + "\" does not fit. " + kind.id() + ": " + kind.help);
        return new Condition(kind, not, arg, number, raw);
    }

    public static List<Condition> parseAll(List<String> lines) {
        List<Condition> out = new ArrayList<>();
        for (String l : lines) out.add(parse(l));
        return List.copyOf(out);
    }

    private static LocalTime[] times(String text) {
        String[] t = text.split("-");
        if (t.length != 2 || !t[0].strip().matches("\\d{1,2}:\\d{2}") || !t[1].strip().matches("\\d{1,2}:\\d{2}")) return null;
        try {
            return new LocalTime[] {Schedule.time(t[0].strip()), Schedule.time(t[1].strip())};
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }

    private static boolean among(String list, String what) {
        return what != null && Arrays.stream(list.split(",")).anyMatch(x -> x.strip().equalsIgnoreCase(what));
    }

    public boolean test(Facts f) {
        boolean is = switch (kind) {
            case PERMISSION -> f.permission(text);
            case WORLD -> among(text, f.world());
            case RANK -> among(text, f.rank());
            case GAMEMODE -> text.equalsIgnoreCase(f.gamemode());
            case LEVEL -> f.level() >= number;
            case PLAYTIME -> f.playtime() >= number;
            case BALANCE -> f.balance() >= number;
            case PLAYERS -> f.online() >= number;
            case TIME -> {
                LocalTime[] t = times(text);
                LocalTime now = f.now().toLocalTime();
                // 22:00-06:00 goes over midnight.
                yield t[0].isAfter(t[1]) ? !now.isBefore(t[0]) || now.isBefore(t[1]) : !now.isBefore(t[0]) && now.isBefore(t[1]);
            }
            case DAY -> {
                DayOfWeek today = f.now().getDayOfWeek();
                yield Schedule.days(text).contains(today);
            }
            case CHANCE -> f.roll() < number;
            case MODULE -> f.module(text.toLowerCase(Locale.ROOT));
        };
        return is != not;
    }

    /** The first condition that does not hold, or null. {@code player} chooses the player conditions, the others, or both (null). */
    public static Condition unmet(List<Condition> all, Facts facts, Boolean player) {
        for (Condition c : all) if ((player == null || c.kind.player == player) && !c.test(facts)) return c;
        return null;
    }
}
