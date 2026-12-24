package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TwistsTest {

    @Test
    void everyTwistIsDescribedAndCanBeMade() throws IOException {
        String guide = Files.readString(Path.of("../docs/TWISTS.md"));
        Set<String> ids = new HashSet<>(Set.of(Twists.OFF, Twists.RANDOM));
        for (Twist.Info t : Twists.ALL) {
            assertTrue(t.id().matches("[a-z][a-z-]{1,23}"), t.id());
            assertTrue(ids.add(t.id()), t.id() + " exists twice");
            assertFalse(t.name().isBlank(), t.id());
            assertTrue(t.about().length() <= 110, t.id() + ": the sentence is too long for a title");
            assertNotNull(Material.matchMaterial(t.icon()), t.id() + ": no such icon");
            assertNotSame(t.maker().get(), t.maker().get(), t.id() + ": every world needs an object of its own");
            assertTrue(guide.contains("| `" + t.id() + "` |"), t.id() + " is missing in docs/TWISTS.md");
        }
    }

    @Test
    void knowsWhatCanBeChosen() {
        assertEquals(Twists.ALL.size() + 2, Twists.choices().length);
        assertSame(SizeTwist.TINY, Twists.find("TINY"));
        assertNull(Twists.find("random"));
        assertEquals("No twist", Twists.label("off"));
        assertEquals("Random", Twists.label("random"));
    }

    @Test
    void neverDrawsTheSameTwice() {
        Random chance = new Random(1);
        Twist.Info last = null;
        for (int i = 0; i < 200; i++) {
            Twist.Info next = Twists.draw(Twists.ALL, last, chance);
            assertNotSame(last, next);
            last = next;
        }
        assertSame(last, Twists.draw(List.of(last), last, chance));
    }

    @Test
    void randomDropsLeaveOutWhatOnlyStaffShouldHave() {
        for (String no : List.of("COMMAND_BLOCK", "CHAIN_COMMAND_BLOCK", "COMMAND_BLOCK_MINECART", "BEDROCK", "BARRIER", "LIGHT", "STRUCTURE_VOID", "DEBUG_STICK", "ZOMBIE_SPAWN_EGG", "SPAWNER")) {
            assertTrue(RandomDropsTwist.staffOnly(no), no);
        }
        for (String yes : List.of("DIAMOND", "LIGHT_BLUE_WOOL", "LIGHTNING_ROD", "ELYTRA", "DIRT")) assertFalse(RandomDropsTwist.staffOnly(yes), yes);
    }

    @Test
    void gravityGrowsAndStartsAgain() {
        assertEquals(0.3, GravityTwist.strength(0));
        assertEquals(0.3, GravityTwist.strength(59));
        assertEquals(0.5, GravityTwist.strength(60));
        assertEquals(4, GravityTwist.strength(7 * 60));
        assertEquals(0.3, GravityTwist.strength(8 * 60));
    }

    @Test
    void effectsNeverKillAtOnce() {
        assertFalse(EffectTwist.fits("instant_damage"));
        assertTrue(EffectTwist.fits("levitation"));
    }
}
