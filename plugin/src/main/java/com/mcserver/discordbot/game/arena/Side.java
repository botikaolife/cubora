package com.mcserver.discordbot.game.arena;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.UUID;

/** The two teams of a team game, and how players are split over them. Pure. */
public enum Side {
    RED("Red", "§c", 0xE03A2F),
    BLUE("Blue", "§9", 0x3F62E0);

    public final String label;
    public final String colour;
    /** Colour of the armour, as 0xRRGGBB. */
    public final int rgb;

    Side(String label, String colour, int rgb) {
        this.label = label;
        this.colour = colour;
        this.rgb = rgb;
    }

    public Side other() {
        return this == RED ? BLUE : RED;
    }

    /** "§cRed" */
    public String shown() {
        return colour + label;
    }

    /**
     * Splits players into two teams whose sizes differ by one at most. The players of one group (a party) stay together
     * as far as that allows. {@code groups} holds everyone once; shuffle it first for a fair draw.
     */
    public static Map<UUID, Side> split(List<List<UUID>> groups) {
        List<List<UUID>> big = new ArrayList<>(groups);
        big.sort(Comparator.comparingInt((List<UUID> g) -> -g.size()));
        int players = groups.stream().mapToInt(List::size).sum();
        int most = (players + 1) / 2;
        int[] size = new int[2];
        Map<UUID, Side> out = new LinkedHashMap<>();
        for (List<UUID> group : big) {
            Side small = size[0] <= size[1] ? RED : BLUE;
            for (UUID u : group) {
                Side side = size[small.ordinal()] < most ? small : small.other();
                size[side.ordinal()]++;
                out.put(u, side);
            }
        }
        return out;
    }
}
