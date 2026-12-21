package com.mcserver.discordbot.pvp;

import java.util.Locale;
import java.util.Set;

/** Pure PvP decisions that do not need a running server, so they can be unit tested. */
public final class PvpRules {

    /**
     * Potion effects that hurt or hinder the victim. Keys are the lower-case effect names, with both the
     * old and the new Mojang spelling where the id was renamed (1.20.3 renamed harm, slow and friends).
     * Beneficial effects (healing, regeneration, speed...) are deliberately absent: a splash heal is allowed.
     */
    private static final Set<String> HARMFUL = Set.of(
            "poison", "harm", "instant_damage", "slowness", "slow", "weakness", "wither",
            "blindness", "hunger", "mining_fatigue", "slow_digging", "nausea", "confusion",
            "levitation", "darkness", "unluck", "bad_luck");

    private PvpRules() { }

    /** True if the effect (a key such as {@code poison} or {@code minecraft:poison}) is a harmful one. */
    public static boolean isHarmfulEffect(String key) {
        if (key == null) return false;
        String clean = key.toLowerCase(Locale.ROOT);
        int colon = clean.indexOf(':');
        if (colon >= 0) clean = clean.substring(colon + 1);
        return HARMFUL.contains(clean);
    }

    /** A hit between two players is blocked when either side has PvP off. */
    public static boolean blocksHit(boolean attackerEnabled, boolean victimEnabled) {
        return !attackerEnabled || !victimEnabled;
    }

    /** Formats "wait N seconds" the same way everywhere. */
    public static String cooldownMessage(long seconds) {
        return "Wait " + seconds + " more second" + (seconds == 1 ? "" : "s") + " before changing PvP again.";
    }
}
