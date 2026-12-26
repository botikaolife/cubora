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
        assertEquals("No challenge", Twists.label("off"));
        assertEquals("Random", Twists.label("random"));
    }

    @Test
    void severalCanBeTickedButNotTwoThatClash() {
        assertEquals("tiny,lava-floor", Twists.read("Tiny, lava-floor"));
        assertEquals("lava-floor,giant", Twists.read("tiny,lava-floor,giant"));
        assertEquals("stack-drops", Twists.read("random-drops,stack-drops"));
        assertNull(Twists.read("tiny,nothing"));
        assertNull(Twists.read("tiny,random"));
        assertEquals("tiny,swap", Twists.toggle("tiny", "swap"));
        assertEquals("off", Twists.toggle("tiny", "tiny"));
        assertEquals("swap", Twists.toggle("random", "swap"));
        assertEquals("Tiny players, Death swap", Twists.label("tiny,swap"));
    }

    @Test
    void theLauncherOffersTheSameTwists() throws IOException {
        String launcher = Files.readString(Path.of("../launcher/src/main/core/worlds.js"));
        for (Twist.Info t : Twists.ALL) assertTrue(launcher.contains("{ id: '" + t.id() + "', name: '" + t.name() + "'"), t.id() + " differs in launcher worlds.js");
    }

    @Test
    void theNumbersOfTheNewestOnes() {
        assertEquals(48, CopyWorldTwist.steps().size());
        assertEquals(256, BreakAllTwist.drops(4, 3000));
        assertEquals(12, BreakAllTwist.drops(4, 3));
        assertEquals(2, MobDoubleTwist.back(1));
        assertEquals(4, MobDoubleTwist.back(2));
        assertEquals(8, MobDoubleTwist.back(50));
        assertEquals(0, GrowTimeTwist.extra(59));
        assertEquals(0.5, GrowTimeTwist.extra(60));
        assertEquals(9, GrowTimeTwist.extra(100_000));
    }

    @Test
    void neverDrawsTheSameTwice() {
        Random chance = new Random(1);
        Twist.Info last = null;
        for (int i = 0; i < 200; i++) {
            Twist.Info next = Twists.draw(Twists.ALL, last, 1, chance);
            assertNotSame(VoicesTwist.INFO, next);
            assertNotSame(last, next);
            assertTrue(next.players() == 1, "drawn for one player");
            last = next;
        }
        assertSame(last, Twists.draw(List.of(last), last, 1, chance));
    }

    @Test
    void randomDropsLeaveOutWhatOnlyStaffShouldHave() {
        for (String no : List.of("COMMAND_BLOCK", "CHAIN_COMMAND_BLOCK", "COMMAND_BLOCK_MINECART", "BEDROCK", "BARRIER", "LIGHT", "STRUCTURE_VOID", "DEBUG_STICK", "ZOMBIE_SPAWN_EGG", "SPAWNER")) {
            assertTrue(RandomDropsTwist.staffOnly(no), no);
        }
        for (String yes : List.of("DIAMOND", "LIGHT_BLUE_WOOL", "LIGHTNING_ROD", "ELYTRA", "DIRT")) assertFalse(RandomDropsTwist.staffOnly(yes), yes);
    }

    @Test
    void twistsThatAreGoneAreLeftOut() {
        assertEquals("tiny", Twists.read("tiny,gravity"));
        assertEquals("off", Twists.read("mixed-mobs"));
        assertNull(Twists.read("gravity,nothing"));
    }

    @Test
    void aSentenceNamesABlock() {
        assertEquals(Material.OAK_LOG, SayTwist.named("no more oak log!"));
        assertEquals(Material.STONE, SayTwist.named("Stone"));
        assertNull(SayTwist.named("hello there, air"));
    }

    @Test
    void growingHasALimit() {
        assertEquals(0, GrowTwist.extra(19));
        assertEquals(0.25, GrowTwist.extra(20));
        assertEquals(3, GrowTwist.extra(100_000));
    }

    @Test
    void theSafeBlockCanBeStoodOnAnywhere() {
        for (Material no : List.of(Material.SAND, Material.GRAVEL, Material.OAK_LEAVES, Material.CHEST, Material.BEDROCK)) assertFalse(OneBlockTwist.fits(no), no.name());
        for (Material yes : List.of(Material.GRASS_BLOCK, Material.OAK_PLANKS, Material.STONE)) assertTrue(OneBlockTwist.fits(yes), yes.name());
        assertEquals("one-block", Twists.read("lava-floor,one-block"), "both at once can't be survived");
    }

    @Test
    void manyDropsAreCountedInStacks() {
        assertEquals(List.of(64, 36), ManyDropsTwist.stacks(1, 100, 64));
        assertEquals(10, ManyDropsTwist.stacks(1, 100, 1).size());
        assertEquals(200, ManyDropsTwist.stacks(2, 100, 16).stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void levelsAndMinutesHaveALimit() {
        assertEquals(3, LevelHeartsTwist.hearts(0));
        assertEquals(40, LevelHeartsTwist.hearts(1000));
        assertEquals(0, FasterTwist.steps(59));
        assertEquals(15, FasterTwist.steps(100_000));
        assertNotNull(LuckTwist.treasure(0));
    }

    @Test
    void effectsNeverKillAtOnce() {
        assertFalse(EffectTwist.fits("instant_damage"));
        assertFalse(EffectTwist.fits("levitation"), "a minute of it ends with a deadly fall");
        assertTrue(EffectTwist.fits("speed"));
    }
}
