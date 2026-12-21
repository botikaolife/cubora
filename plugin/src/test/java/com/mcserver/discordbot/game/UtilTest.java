package com.mcserver.discordbot.game;

import com.mcserver.discordbot.game.kit.KitCooldown;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Names;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UtilTest {

    @Test
    void moneyParsesPlainDecimalAndSuffixedAmounts() {
        assertEquals(10_000, Money.parse("100").getAsLong());
        assertEquals(1_250, Money.parse("12.5").getAsLong());
        assertEquals(100_000_00L, Money.parse("100,000").getAsLong());
        assertEquals(2_000_00L, Money.parse("2k").getAsLong());
        assertEquals(150_000_000L, Money.parse("1.5m").getAsLong());
        assertEquals(1, Money.parse("0.01").getAsLong());
    }

    @Test
    void moneyTreatsCommasOnlyAsThousandsSeparators() {
        assertEquals(123_456_750L, Money.parse("1,234,567.50").getAsLong());
        for (String bad : new String[]{"12,50", "1,00", "0,5", "1,0000", ",100", "100,", "1.000,50"}) {
            assertTrue(Money.parse(bad).isEmpty(), "should reject '" + bad + "'");
        }
    }

    @Test
    void moneyRejectsNonsense() {
        for (String bad : new String[]{"", " ", "-5", "0", "0.001", "1.234", "abc", "NaN", "1e5", "5%", "1k2", "99999999999999999999"}) {
            assertTrue(Money.parse(bad).isEmpty(), "should reject '" + bad + "'");
        }
        assertTrue(Money.parse(null).isEmpty());
    }

    @Test
    void moneyFormatsWholeAndFractionalAmounts() {
        assertEquals("$1,234", Money.format(123_400, "$"));
        assertEquals("$1,234.50", Money.format(123_450, "$"));
        assertEquals("$0.05", Money.format(5, "$"));
        assertEquals("$0", Money.format(0, "$"));
    }

    @Test
    void durationsParseAndFormat() {
        assertEquals(1800, Durations.parseSeconds("30m").getAsLong());
        assertEquals(86_400, Durations.parseSeconds("24h").getAsLong());
        assertEquals(604_800, Durations.parseSeconds("1w").getAsLong());
        assertEquals(45, Durations.parseSeconds("45").getAsLong());
        assertTrue(Durations.parseSeconds("tomorrow").isEmpty());
        assertTrue(Durations.parseSeconds("-1h").isEmpty());
        assertEquals("1d 2h 3m", Durations.format(86_400 + 7_200 + 180));
        assertEquals("45s", Durations.format(45));
        assertEquals("0s", Durations.format(0));
        assertEquals("0s", Durations.format(-5));
    }

    @Test
    void namesAllowOnlySafeCharacters() {
        assertTrue(Names.isValid("base_1"));
        assertTrue(Names.isValid("A-b"));
        assertFalse(Names.isValid(""));
        assertFalse(Names.isValid("has space"));
        assertFalse(Names.isValid("semi;colon"));
        assertFalse(Names.isValid("x".repeat(25)));
        assertFalse(Names.isValid(null));
    }

    @Test
    void kitCooldownArithmetic() {
        assertEquals(0, KitCooldown.remaining(null, 3600, 1000));
        assertEquals(KitCooldown.ONCE, KitCooldown.remaining(5L, KitCooldown.ONCE, 1000));
        assertEquals(0, KitCooldown.remaining(null, KitCooldown.ONCE, 1000));
        assertEquals(2600, KitCooldown.remaining(0L, 3600, 1000));
        assertEquals(0, KitCooldown.remaining(0L, 3600, 5000));
        assertEquals(0, KitCooldown.remaining(500L, 0, 1000));
    }
}
