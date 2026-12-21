package com.mcserver.discordbot.pvp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PvpRulesTest {

    @Test
    void harmfulAndHelpfulPotionEffects() {
        for (String bad : new String[] {"POISON", "HARM", "instant_damage", "minecraft:slowness", "SLOW", "WEAKNESS", "WITHER", "BLINDNESS"}) {
            assertTrue(PvpRules.isHarmfulEffect(bad), bad);
        }
        for (String good : new String[] {"HEAL", "instant_health", "REGENERATION", "SPEED", "STRENGTH", "FIRE_RESISTANCE"}) {
            assertFalse(PvpRules.isHarmfulEffect(good), good);
        }
        assertFalse(PvpRules.isHarmfulEffect(null));
    }

    @Test
    void aHitIsBlockedWhenEitherSideHasPvpOff() {
        assertFalse(PvpRules.blocksHit(true, true));
        assertTrue(PvpRules.blocksHit(false, true));
        assertTrue(PvpRules.blocksHit(true, false));
        assertTrue(PvpRules.blocksHit(false, false));
    }

    @Test
    void cooldownCountsDownRoundsUpAndExpires() {
        PvpCooldown cooldown = new PvpCooldown(30);
        UUID id = UUID.randomUUID();
        assertEquals(0, cooldown.remainingSeconds(id, 0));
        cooldown.markToggled(id, 1000);
        assertEquals(18, cooldown.remainingSeconds(id, 1000 + 12_500));
        assertEquals(0, cooldown.remainingSeconds(id, 1000 + 30_000));
        cooldown.markToggled(id, 5000);
        cooldown.forget(id);
        assertEquals(0, cooldown.remainingSeconds(id, 5001));
    }

    @Test
    void cooldownOfZeroIsOff() {
        PvpCooldown cooldown = new PvpCooldown(0);
        UUID id = UUID.randomUUID();
        cooldown.markToggled(id, 1000);
        assertFalse(cooldown.isEnabled());
        assertEquals(0, cooldown.remainingSeconds(id, 1001));
    }

    @Test
    void cooldownMessageIsGrammatical() {
        assertTrue(PvpRules.cooldownMessage(1).contains("1 more second "));
        assertTrue(PvpRules.cooldownMessage(5).contains("5 more seconds "));
    }

    @Test
    void configurableDefaultAppliesUntilThePlayerChooses() {
        try (Database db = Database.openInMemory()) {
            UUID id = UUID.randomUUID();
            PvpStore off = new PvpStore(db, false);
            assertFalse(off.isEnabled(id));
            assertFalse(off.defaultEnabled());
            off.setEnabled(id, true);
            assertTrue(off.isEnabled(id));
            off.unload(id);
            assertFalse(off.isEnabled(id), "back to the default once the choice is forgotten");
        }
    }
}
