package com.mcserver.discordbot.game.twist;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.random.RandomGenerator;

/** Every twist there is. Pure. */
public final class Twists {

    /** <b>Add a new twist here.</b> The order is the one of the menu. */
    static final List<Twist.Info> ALL = List.of(
            SizeTwist.TINY,
            SizeTwist.GIANT,
            RandomDropsTwist.INFO,
            StackDropsTwist.INFO,
            LavaFloorTwist.INFO,
            OneBlockTwist.INFO,
            EffectTwist.INFO,
            SharedHealthTwist.INFO,
            GravityTwist.INFO,
            BoomTwist.INFO,
            SurpriseTwist.INFO,
            SwapTwist.INFO,
            MixedMobsTwist.INFO);

    public static final String OFF = "off";
    /** One after the other, drawn by chance. */
    public static final String RANDOM = "random";

    private Twists() { }

    public static Twist.Info find(String id) {
        for (Twist.Info t : ALL) if (t.id().equals(id.toLowerCase(Locale.ROOT))) return t;
        return null;
    }

    private static List<String> choices(List<Twist.Info> from) {
        List<String> out = new ArrayList<>(List.of(OFF, RANDOM));
        for (Twist.Info t : from) out.add(t.id());
        return List.copyOf(out);
    }

    /** What can be chosen for a world, on any version of Minecraft. */
    public static String[] choices() {
        return choices(ALL).toArray(String[]::new);
    }

    static List<Twist.Info> here() {
        return ALL.stream().filter(Twist.Info::works).toList();
    }

    /** What can be chosen on this server. */
    public static List<String> choicesHere() {
        return choices(here());
    }

    public static String label(String choice) {
        Twist.Info t = find(choice);
        return t != null ? t.name() : choice.equals(RANDOM) ? "Random" : "No twist";
    }

    /** Draws a twist, never the same one twice in a row. */
    static Twist.Info draw(List<Twist.Info> from, Twist.Info last, RandomGenerator chance) {
        List<Twist.Info> rest = from.stream().filter(t -> t != last).toList();
        return rest.isEmpty() ? last : rest.get(chance.nextInt(rest.size()));
    }
}
