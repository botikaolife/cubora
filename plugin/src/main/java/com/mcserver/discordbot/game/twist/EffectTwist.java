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

    static final Info INFO = Info.of("random-effect", "Effect of the minute", "Every minute each player gets another random effect, good or bad.", "POTION", EffectTwist::new);

    private static final int SECONDS = 60;
    private static final int TICKS = 20;
    /** They would kill by themselves, or do nothing one can notice. */
    private static final Set<String> NOT = Set.of("instant_damage", "instant_health", "wither", "bad_omen", "raid_omen", "trial_omen", "hero_of_the_village", "unluck", "luck", "conduit_power");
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
            p.addPotionEffect(new PotionEffect(type, SECONDS * TICKS, level));
            stage.hint(p, "§dYou have " + type.getKey().getKey().toLowerCase(Locale.ROOT).replace('_', ' ') + " " + (level + 1) + " for a minute!");
        }
    }
}
