package com.mcserver.discordbot.game.twist;

import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.StreamSupport;

import org.bukkit.Registry;

/** A new potion effect for everyone, every minute. */
final class EffectTwist extends Twist {

    static final Info INFO = Info.of("random-effect", "Effect of the minute", "Every minute each player gets another random effect, good or bad.", "POTION", EffectTwist::new)
            .how("Good effects last the whole minute, bad ones 20 seconds. Milk takes them away.");

    private static final int SECONDS = 60;
    private static final int TICKS = 20;
    /** They would kill by themselves, or do nothing one can notice. */
    private static final Set<String> NOT = Set.of("instant_damage", "instant_health", "wither", "bad_omen", "raid_omen", "trial_omen", "hero_of_the_village", "unluck", "luck", "conduit_power",
            // A minute of it ends with a deadly fall, or it only matters for whoever fights you.
            "levitation", "infested", "oozing", "weaving", "wind_charged");
    private static final Set<String> BAD = Set.of("blindness", "darkness", "hunger", "mining_fatigue", "slow_digging", "nausea", "confusion", "poison", "slowness", "slow", "weakness");
    private static final int BAD_SECONDS = 20;
    private static final int STRONGEST = 3;

    private int clock = SECONDS - 5;

    static boolean fits(String effect) {
        return !NOT.contains(effect);
    }

    @Override
    protected void second() {
        if (++clock < SECONDS) {
            if (SECONDS - clock <= 5) for (Player p : stage.players()) stage.hint(p, "§eNew effect in " + (SECONDS - clock) + "...");
            return;
        }
        clock = 0;
        List<PotionEffectType> all = StreamSupport.stream(Registry.POTION_EFFECT_TYPE.spliterator(), false).filter(t -> fits(t.getKey().getKey())).toList();
        for (Player p : stage.players()) {
            PotionEffectType type = stage.any(all);
            int level = stage.chance(STRONGEST);
            String name = type.getKey().getKey().toLowerCase(Locale.ROOT);
            int lasts = BAD.contains(name) ? BAD_SECONDS : SECONDS;
            p.addPotionEffect(new PotionEffect(type, lasts * TICKS, level));
            stage.hint(p, "§dYou have " + name.replace('_', ' ') + " " + (level + 1) + " for " + lasts + " seconds!");
        }
    }
}
