package com.mcserver.discordbot.game.combat;

import java.util.Map;

/** How hard weapons hit before Minecraft 1.9, compared with now. Pure. */
final class OldCombatRules {

    private static final Map<String, Double> OLD_SWORD = Map.of("WOODEN", 5.0, "GOLDEN", 5.0, "STONE", 6.0, "COPPER", 6.0, "IRON", 7.0, "DIAMOND", 8.0, "NETHERITE", 9.0);
    private static final Map<String, Double> NEW_SWORD = Map.of("WOODEN", 4.0, "GOLDEN", 4.0, "STONE", 5.0, "COPPER", 5.0, "IRON", 6.0, "DIAMOND", 7.0, "NETHERITE", 8.0);
    private static final Map<String, Double> OLD_AXE = Map.of("WOODEN", 4.0, "GOLDEN", 4.0, "STONE", 5.0, "COPPER", 5.0, "IRON", 6.0, "DIAMOND", 7.0, "NETHERITE", 8.0);
    private static final Map<String, Double> NEW_AXE = Map.of("WOODEN", 7.0, "GOLDEN", 7.0, "STONE", 9.0, "COPPER", 9.0, "IRON", 9.0, "DIAMOND", 9.0, "NETHERITE", 10.0);

    private OldCombatRules() { }

    /** What the damage of a hit is multiplied with. 1 for everything that is no sword and no axe. */
    static double times(String weapon) {
        int end = weapon.lastIndexOf('_');
        if (end < 0) return 1;
        String made = weapon.substring(0, end);
        Map<String, Double> before = weapon.endsWith("_SWORD") ? OLD_SWORD : weapon.endsWith("_AXE") ? OLD_AXE : null;
        if (before == null || !before.containsKey(made)) return 1;
        return before.get(made) / (weapon.endsWith("_SWORD") ? NEW_SWORD : NEW_AXE).get(made);
    }
}
