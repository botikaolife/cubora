package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.util.Places;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One arena as staff set it up. Pure: no live Bukkit objects. */
public final class Arena {

    /** Most blocks an arena box may hold. */
    public static final long MAX_VOLUME = 500_000;

    public final long id;
    public final String name;
    public final GameKind game;
    /** Players can only join an open arena. */
    public boolean open;
    public String world = "";
    public int[] cornerA;
    public int[] cornerB;
    public final List<SavedLocation> spawns = new ArrayList<>();
    public SavedLocation watch;
    /** Below this height a player has fallen; null = two blocks above the bottom of the box, or just below the lowest spawn. */
    public Double out;
    public int min;
    public int max;
    public int seconds;
    /** What players fight with, as an encoded {@code KeptState}; "" for the built-in kit. */
    public String kit = "";
    public Floor floor;
    public final List<int[]> checkpoints = new ArrayList<>();
    public int[] finish;
    /** Team games: where each team starts, by {@link Side#ordinal()}. */
    private final List<List<SavedLocation>> teamSpawns = List.of(new ArrayList<>(), new ArrayList<>());
    /** Capture the flag: the block each flag stands on top of, by {@link Side#ordinal()}. */
    public final int[][] flags = new int[2][];
    /** Points a team needs to win; 0 in games without points. */
    public int goal;

    public Arena(long id, String name, GameKind game) {
        this.id = id;
        this.name = name;
        this.game = game;
        this.min = game.min;
        this.max = game.max;
        this.seconds = game.seconds;
        this.goal = game.goal();
    }

    public List<SavedLocation> spawns(Side side) {
        return teamSpawns.get(side.ordinal());
    }

    /** Every place a player can start at in this arena's game. */
    public List<SavedLocation> starts() {
        if (!game.teams()) return spawns;
        List<SavedLocation> all = new ArrayList<>(spawns(Side.RED));
        all.addAll(spawns(Side.BLUE));
        return all;
    }

    public Region region() {
        return cornerA == null || cornerB == null ? null : Region.of(cornerA, cornerB);
    }

    public double outHeight() {
        return out != null ? out : Math.min(region().y1() + 2, starts().stream().mapToDouble(SavedLocation::y).min().orElse(Double.MAX_VALUE) - 1);
    }

    /** What is still missing before this arena can open, in words; empty when it is ready. */
    public List<String> missing() {
        List<String> need = new ArrayList<>();
        Region r = region();
        if (r == null) need.add("both corners (pos1 and pos2)");
        else if (r.volume() > MAX_VOLUME) need.add("a smaller box (at most " + MAX_VOLUME + " blocks)");
        if (game.teams()) {
            for (Side s : Side.values()) if (spawns(s).isEmpty()) need.add("a spawn for the " + s.label + " team (" + s.name().toLowerCase(Locale.ROOT) + "spawn)");
        } else if (spawns.isEmpty()) need.add("a spawn");
        else if (game.fights() && spawns.size() < 2) need.add("a second spawn");
        if (r != null) {
            for (SavedLocation s : starts()) {
                if (!s.world().equals(world) || !r.near(s.x(), s.y(), s.z(), 0)) {
                    need.add("spawns inside the box");
                    break;
                }
            }
            if (game.falls()) {
                for (SavedLocation s : spawns) {
                    if (s.y() <= outHeight()) {
                        need.add("an out height below the spawns");
                        break;
                    }
                }
            }
        }
        if (game.breaksFloor() && (floor == null || floor.size() == 0)) need.add("the floor (stand on it and use floor)");
        if (game == GameKind.PARKOUR && finish == null) need.add("the finish");
        if (game == GameKind.CTF) {
            for (Side s : Side.values()) {
                int[] f = flags[s.ordinal()];
                if (f == null) need.add("the " + s.label + " flag (" + s.name().toLowerCase(Locale.ROOT) + "flag)");
                else if (r != null && !r.near(f[0], f[1], f[2], 0)) need.add("the " + s.label + " flag inside the box");
            }
        }
        return need;
    }

    public String write() {
        StringBuilder sb = new StringBuilder();
        line(sb, "world", world);
        if (cornerA != null) line(sb, "a", ints(cornerA));
        if (cornerB != null) line(sb, "b", ints(cornerB));
        for (SavedLocation s : spawns) line(sb, "spawn", Places.write(s));
        if (watch != null) line(sb, "watch", Places.write(watch));
        if (out != null) line(sb, "out", String.format(Locale.ROOT, "%.2f", out));
        line(sb, "min", String.valueOf(min));
        line(sb, "max", String.valueOf(max));
        line(sb, "seconds", String.valueOf(seconds));
        if (!kit.isEmpty()) line(sb, "kit", kit);
        if (floor != null) line(sb, "floor", floor.write());
        for (int[] c : checkpoints) line(sb, "checkpoint", ints(c));
        if (finish != null) line(sb, "finish", ints(finish));
        for (Side s : Side.values()) {
            String key = s.name().toLowerCase(Locale.ROOT);
            for (SavedLocation at : spawns(s)) line(sb, key + "spawn", Places.write(at));
            if (flags[s.ordinal()] != null) line(sb, key + "flag", ints(flags[s.ordinal()]));
        }
        if (goal != game.goal()) line(sb, "goal", String.valueOf(goal));
        return sb.toString();
    }

    private static void line(StringBuilder sb, String key, String value) {
        if (!value.isEmpty()) sb.append(key).append(' ').append(value).append('\n');
    }

    private static String ints(int[] v) {
        return v[0] + " " + v[1] + " " + v[2];
    }

    private static int[] ints(String text) {
        String[] p = text.split(" ");
        return new int[] {Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])};
    }

    /** Reads what {@link #write} made. Lines it does not know are skipped. */
    public static Arena read(long id, String name, GameKind game, boolean open, String data) {
        Arena a = new Arena(id, name, game);
        a.open = open;
        String floor = null;
        for (String line : data.split("\n")) {
            int space = line.indexOf(' ');
            if (space < 1) continue;
            String value = line.substring(space + 1);
            switch (line.substring(0, space)) {
                case "world" -> a.world = value;
                case "a" -> a.cornerA = ints(value);
                case "b" -> a.cornerB = ints(value);
                case "spawn" -> { if (Places.read(value) != null) a.spawns.add(Places.read(value)); }
                case "watch" -> a.watch = Places.read(value);
                case "out" -> a.out = Double.valueOf(value);
                case "min" -> a.min = Integer.parseInt(value);
                case "max" -> a.max = Integer.parseInt(value);
                case "seconds" -> a.seconds = Integer.parseInt(value);
                case "kit" -> a.kit = value;
                case "floor" -> floor = value;
                case "checkpoint" -> a.checkpoints.add(ints(value));
                case "finish" -> a.finish = ints(value);
                case "redspawn", "bluespawn" -> {
                    Side side = line.startsWith("red") ? Side.RED : Side.BLUE;
                    if (Places.read(value) != null) a.spawns(side).add(Places.read(value));
                }
                case "redflag" -> a.flags[0] = ints(value);
                case "blueflag" -> a.flags[1] = ints(value);
                case "goal" -> a.goal = Integer.parseInt(value);
                default -> { }
            }
        }
        if (floor != null) a.floor = Floor.read(floor, a.region());
        return a;
    }
}
