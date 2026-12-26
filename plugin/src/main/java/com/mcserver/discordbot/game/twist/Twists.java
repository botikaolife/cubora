package com.mcserver.discordbot.game.twist;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.random.RandomGenerator;

/** Every challenge there is. Players read "challenge"; commands, settings and stored choices say "twist". Pure. */
public final class Twists {

    /** <b>Add a new twist here.</b> The order is the one of the menu. */
    static final List<Twist.Info> ALL = List.of(
            SizeTwist.TINY,
            SizeTwist.TINY_REAL,
            SizeTwist.GIANT,
            BreakAllTwist.INFO,
            CopyWorldTwist.INFO,
            GrowTimeTwist.INFO,
            CraftBombTwist.INFO,
            BlockGoneTwist.INFO,
            MobDoubleTwist.INFO,
            RandomDropsTwist.INFO,
            StackDropsTwist.INFO,
            ManyDropsTwist.INFO,
            LuckTwist.INFO,
            GiftTwist.INFO,
            ItemRainTwist.INFO,
            ItemHuntTwist.INFO,
            LavaFloorTwist.INFO,
            RisingTwist.INFO,
            OneBlockTwist.INFO,
            LetterTwist.INFO,
            SayTwist.INFO,
            EffectTwist.INFO,
            SharedHealthTwist.INFO,
            SwapTwist.INFO,
            GrowTwist.INFO,
            FasterTwist.INFO,
            LevelHeartsTwist.INFO,
            VoicesTwist.INFO);

    /** Twists that change the same thing, so a world can only have one of each set. */
    private static final List<Set<String>> EITHER = List.of(Set.of("tiny", "tiny-real", "giant", "grow", "grow-minutes"), Set.of("random-drops", "stack-drops", "many-drops"), Set.of("lava-floor", "one-block"), Set.of("break-all", "copy-world"), Set.of("letters", "say-it", "block-gone"));

    /** Twists that are gone. A world that was given one keeps its other twists. */
    private static final Set<String> RETIRED = Set.of("gravity", "exploding-mobs", "surprise-mobs", "mixed-mobs");

    public static final String OFF = "off";
    /** The twist that needs the module {@code sounds} too. */
    public static final String VOICES = VoicesTwist.ID;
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

    /**
     * What a world was given: "off", "random", or twists with commas between them. Null when there is something else in
     * it. Of two that don't go together, the later one stays.
     */
    public static String read(String text) {
        String value = text.toLowerCase(Locale.ROOT).replace(" ", "");
        if (value.equals(OFF) || value.equals(RANDOM)) return value;
        List<String> out = new ArrayList<>();
        boolean retired = false;
        for (String id : value.split(",")) {
            if (id.isEmpty()) continue;
            if (RETIRED.contains(id)) {
                retired = true;
                continue;
            }
            if (find(id) == null) return null;
            out.removeIf(other -> other.equals(id) || clash(other, id));
            out.add(id);
        }
        return out.isEmpty() ? retired ? OFF : null : String.join(",", out);
    }

    static boolean clash(String a, String b) {
        return EITHER.stream().anyMatch(set -> set.contains(a) && set.contains(b));
    }

    /** The twists named in a choice; empty for "off" and "random". */
    public static List<String> picked(String choice) {
        return choice.equals(OFF) || choice.equals(RANDOM) ? List.of() : List.of(choice.split(","));
    }

    /** A choice with one twist ticked or unticked. */
    static String toggle(String choice, String id) {
        List<String> now = new ArrayList<>(picked(choice));
        if (!now.remove(id)) now.add(id);
        return now.isEmpty() ? OFF : read(String.join(",", now));
    }

    public static String label(String choice) {
        if (choice.equals(RANDOM)) return "Random";
        List<String> names = new ArrayList<>();
        for (String id : picked(choice)) if (find(id) != null) names.add(find(id).name());
        return names.isEmpty() ? "No challenge" : String.join(", ", names);
    }

    /** Draws a twist that enough players are there for, never the same one twice in a row. */
    static Twist.Info draw(List<Twist.Info> from, Twist.Info last, int players, RandomGenerator chance) {
        List<Twist.Info> rest = from.stream().filter(t -> t != last && t.players() <= players && t != VoicesTwist.INFO && t != GiftTwist.INFO).toList(); // these two change nothing about the game
        return rest.isEmpty() ? last : rest.get(chance.nextInt(rest.size()));
    }
}
