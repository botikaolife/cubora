package com.mcserver.discordbot.game.kit;

import com.mcserver.discordbot.game.rank.Rank;
import com.mcserver.discordbot.game.rank.RankFile;
import com.mcserver.discordbot.game.rank.RankSet;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KitSpecTest {

    private static void bad(Runnable r) {
        assertThrows(IllegalArgumentException.class, r::run);
    }

    @Test
    void kitIds() {
        KitSpec.checkId("starter");
        KitSpec.checkId("Vip_2-x");
        KitSpec.checkId("a".repeat(24));
        bad(() -> KitSpec.checkId(""));
        bad(() -> KitSpec.checkId("a".repeat(25)));
        bad(() -> KitSpec.checkId("my kit"));
        bad(() -> KitSpec.checkId("vip.kit"));
        bad(() -> KitSpec.checkId(null));
    }

    @Test
    void cooldowns() {
        assertEquals(KitCooldown.ONCE, KitSpec.cooldown("once"));
        assertEquals(KitCooldown.ONCE, KitSpec.cooldown(" ONCE "));
        assertEquals(0, KitSpec.cooldown("none"));
        assertEquals(0, KitSpec.cooldown("0"));
        assertEquals(0, KitSpec.cooldown(0));
        assertEquals(0, KitSpec.cooldown(null));
        assertEquals(3600, KitSpec.cooldown(3600));
        assertEquals(86_400, KitSpec.cooldown("24h"));
        assertEquals(604_800, KitSpec.cooldown("7d"));
        assertEquals(604_800, KitSpec.cooldown("1w"));
        assertEquals(1_800, KitSpec.cooldown("30m"));
        // YAML 1.1 reads an unquoted "no" or "off" as false: that means none, not an error.
        assertEquals(0, KitSpec.cooldown(Boolean.FALSE));
        assertEquals(0, KitSpec.cooldown("no"));
        bad(() -> KitSpec.cooldown(Boolean.TRUE));
        bad(() -> KitSpec.cooldown("soon"));
        bad(() -> KitSpec.cooldown("1d12h"));
        bad(() -> KitSpec.cooldown(""));
        bad(() -> KitSpec.cooldown(-5));
        bad(() -> KitSpec.cooldown(1.5));
        bad(() -> KitSpec.cooldown(Double.NaN));
    }

    @Test
    void prices() {
        assertEquals(0, KitSpec.price(null));
        assertEquals(0, KitSpec.price(0));
        assertEquals(5.0, KitSpec.price(5));
        assertEquals(19.99, KitSpec.price(19.99));
        bad(() -> KitSpec.price(-1));
        bad(() -> KitSpec.price(Double.NaN));          // used to become "free"
        bad(() -> KitSpec.price(Double.POSITIVE_INFINITY));
        bad(() -> KitSpec.price(1e13));
        bad(() -> KitSpec.price("$5"));
        bad(() -> KitSpec.price("5"));
        bad(() -> KitSpec.price(Boolean.TRUE));
    }

    @Test
    void cents() {
        assertEquals(1999, KitSpec.cents(19.99));
        assertEquals(29, KitSpec.cents(0.29));
        assertEquals(250, KitSpec.cents(2.5));
        assertEquals(0, KitSpec.cents(0.001));
        assertEquals(100_000_000_000_000L, KitSpec.cents(KitSpec.MAX_PRICE));
    }

    @Test
    void itemLines() {
        assertEquals(new KitSpec.ItemLine("STONE_SWORD", 1), KitSpec.itemLine("STONE_SWORD 1"));
        assertEquals(new KitSpec.ItemLine("COAL", 1), KitSpec.itemLine("COAL"));
        assertEquals(new KitSpec.ItemLine("TORCH", 16), KitSpec.itemLine("  TORCH    16 "));
        bad(() -> KitSpec.itemLine(""));
        bad(() -> KitSpec.itemLine("   "));
        bad(() -> KitSpec.itemLine(null));
        bad(() -> KitSpec.itemLine("STONE 0"));        // used to become 1 silently
        bad(() -> KitSpec.itemLine("STONE -3"));
        bad(() -> KitSpec.itemLine("STONE x"));
        bad(() -> KitSpec.itemLine("STONE 1.5"));
        bad(() -> KitSpec.itemLine("STONE 1 2"));      // used to ignore the extra word
    }

    @Test
    void mapAmounts() {
        assertEquals(1, KitSpec.amount(null));
        assertEquals(4, KitSpec.amount(4));
        assertEquals(8, KitSpec.amount("8"));
        bad(() -> KitSpec.amount(0));
        bad(() -> KitSpec.amount(2.5));
        bad(() -> KitSpec.amount("many"));
        bad(() -> KitSpec.amount(Boolean.TRUE));
    }

    @Test
    void commands() {
        assertEquals(List.of("give %player% apple", "say hi"),
                KitSpec.cleanCommands(java.util.Arrays.asList("/give %player% apple", "  say hi ", "", "   ", null, "/")));
        assertTrue(KitSpec.cleanCommands(null).isEmpty());
        assertEquals("give Steve_1 apple Steve_1", KitSpec.renderCommand("give %player% apple %player%", "Steve_1"));
    }

    @Test
    void firstJoinRule() {
        long now = 1_000_000;
        assertTrue(KitCooldown.ready(null, KitCooldown.ONCE, now));
        assertFalse(KitCooldown.ready(5L, KitCooldown.ONCE, now));      // wiped player file, kit already claimed once
        assertTrue(KitCooldown.ready(5L, 0, now));
        assertTrue(KitCooldown.ready(now - 90_000, 86_400, now));
        assertFalse(KitCooldown.ready(now - 100, 86_400, now));
    }

    @Test
    void futureClaimDoesNotLockLongerThanOneCooldown() {
        // clock moved back: the stored claim is "after" now
        assertEquals(3600, KitCooldown.remaining(5000L, 3600, 1000));
        assertEquals(3600, KitCooldown.remaining(1000L, 3600, 1000));
        assertEquals(2600, KitCooldown.remaining(0L, 3600, 1000));
    }

    /** The kits.yml that ships in the jar must pass the same checks the server applies. */
    @Test
    @SuppressWarnings("unchecked")
    void shippedKitsFileIsValid() throws Exception {
        Map<String, Object> root;
        try (InputStream in = getClass().getResourceAsStream("/kits.yml")) {
            root = new Yaml().load(in);
        }
        Map<String, Object> kits = (Map<String, Object>) root.get("kits");
        assertTrue(kits.size() >= 3);
        for (Map.Entry<String, Object> e : kits.entrySet()) {
            Map<String, Object> kit = (Map<String, Object>) e.getValue();
            KitSpec.checkId(e.getKey());
            KitSpec.cooldown(kit.get("cooldown"));
            KitSpec.price(kit.get("price"));
            List<Object> items = (List<Object>) kit.get("items");
            assertFalse(items == null || items.isEmpty(), e.getKey() + " has no items");
            for (Object item : items) {
                String material;
                if (item instanceof String text) {
                    material = KitSpec.itemLine(text).material();
                } else {
                    Map<String, Object> map = (Map<String, Object>) item;
                    material = String.valueOf(map.get("material"));
                    KitSpec.amount(map.get("amount"));
                    Object enchants = map.get("enchants");
                    if (enchants != null) {
                        for (Map.Entry<String, Object> en : ((Map<String, Object>) enchants).entrySet()) {
                            assertTrue(en.getKey().matches("[a-z_]+"), "enchantment key " + en.getKey());
                            assertTrue(en.getValue() instanceof Integer n && n >= 1);
                        }
                    }
                }
                assertTrue(material.matches("[A-Z][A-Z_]+"), "material name " + material);
            }
        }
        assertEquals(KitCooldown.ONCE, KitSpec.cooldown(((Map<String, Object>) kits.get("starter")).get("cooldown")));
        assertEquals(86_400, KitSpec.cooldown(((Map<String, Object>) kits.get("daily")).get("cooldown")));
    }

    // ---- rank: (6B3)

    private static final RankSet RANKS = RankFile.parse("""
            ranks:
              member: {weight: 0, default: true, display: "Member"}
              vip:    {weight: 10, display: "VIP"}
              mvp:    {weight: 20}
              "10":   {weight: 30}
            """, w -> { throw new AssertionError("unexpected warning: " + w); });

    private static Optional<Rank> rank(String id) {
        return RANKS.find(id);
    }

    @Test
    void kitRankIsOptionalAndResolvesToTheNameInRanksYml() {
        assertEquals(null, KitSpec.rank(null, RANKS));
        assertEquals("vip", KitSpec.rank("vip", RANKS));
        assertEquals("vip", KitSpec.rank("  VIP ", RANKS), "any case, and the name comes back as ranks.yml writes it");
        assertEquals("10", KitSpec.rank(10, RANKS), "YAML reads rank: 10 as a number");
    }

    @Test
    void kitRankThatCannotBeUsedIsAnErrorNotAnOpenKit() {
        IllegalArgumentException unknown = assertThrows(IllegalArgumentException.class, () -> KitSpec.rank("vpi", RANKS));
        assertTrue(unknown.getMessage().contains("'vpi'") && unknown.getMessage().contains("has: 10, mvp, vip, member"),
                unknown.getMessage());
        IllegalArgumentException none = assertThrows(IllegalArgumentException.class, () -> KitSpec.rank("vip", RankSet.EMPTY));
        assertTrue(none.getMessage().contains("no ranks"), none.getMessage());
        bad(() -> KitSpec.rank("", RANKS));
        bad(() -> KitSpec.rank("   ", RANKS));
        bad(() -> KitSpec.rank(true, RANKS));
        bad(() -> KitSpec.rank(List.of("vip"), RANKS));
        bad(() -> KitSpec.rank(Map.of("name", "vip"), RANKS));
    }

    @Test
    void rankGateMeansThisRankOrHigherByWeight() {
        assertTrue(KitSpec.rankAllows(RANKS, Optional.empty(), null), "no requirement: everyone, even without a rank");
        assertTrue(KitSpec.rankAllows(RANKS, rank("vip"), "vip"), "the same rank");
        assertTrue(KitSpec.rankAllows(RANKS, rank("mvp"), "vip"), "a higher rank");
        assertFalse(KitSpec.rankAllows(RANKS, rank("member"), "vip"), "a lower rank");
        assertTrue(KitSpec.rankAllows(RANKS, rank("member"), "member"), "the default rank passes its own kit");
        assertFalse(KitSpec.rankAllows(RANKS, Optional.empty(), "member"), "no rank at all never passes a rank kit");
    }

    @Test
    void rankGateFailsClosedWhenTheRequiredRankHasGone() {
        // ranks.yml was reloaded without 'vip' while the kit still names it: nobody gets it, not even the top rank.
        assertFalse(KitSpec.rankAllows(RANKS, rank("10"), "gone"));
        assertFalse(KitSpec.rankAllows(RankSet.EMPTY, Optional.empty(), "vip"));
    }
}
