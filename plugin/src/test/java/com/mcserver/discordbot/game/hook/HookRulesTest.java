package com.mcserver.discordbot.game.hook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.api.LandGuard;
import java.lang.reflect.Proxy;
import java.util.logging.Logger;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class HookRulesTest {

    private static Plugin plugin() {
        Logger quiet = Logger.getAnonymousLogger();
        quiet.setUseParentHandlers(false);
        return (Plugin) Proxy.newProxyInstance(HookRulesTest.class.getClassLoader(), new Class<?>[] {Plugin.class}, (self, method, args) -> switch (method.getName()) {
            case "getLogger" -> quiet;
            case "hashCode" -> System.identityHashCode(self);
            case "equals" -> self == args[0];
            default -> null;
        });
    }

    @Test
    void roundingNeverMakesMoney() {
        assertEquals(1010, VaultMoney.cents(10.10, false));
        assertEquals(1010, VaultMoney.cents(10.10, true));
        assertEquals(1, VaultMoney.cents(0.019, false), "giving rounds down");
        assertEquals(2, VaultMoney.cents(0.011, true), "taking rounds up");
        assertEquals(0, VaultMoney.cents(0, true));
        assertEquals(-1, VaultMoney.cents(-0.01, false));
        assertEquals(-1, VaultMoney.cents(Double.NaN, false));
        assertEquals(-1, VaultMoney.cents(Double.POSITIVE_INFINITY, true));
        assertEquals(-1, VaultMoney.cents(1e300, false));
        assertEquals(12.34, VaultMoney.amount(1234));
    }

    @Test
    void withoutOtherPluginsNothingChanges() {
        Outside o = new Outside();
        assertTrue(o.allows(null, null, LandGuard.Use.CLAIM));
        assertTrue(o.groups(new java.util.UUID(0, 1)).isEmpty());
        assertFalse(o.hasSelections());
    }

    @Test
    void oneNoIsEnoughAndABrokenGuardIsANo() {
        Outside o = new Outside();
        Plugin a = plugin();
        Plugin b = plugin();
        o.guard(a, (player, at, use) -> true);
        assertTrue(o.allows(null, null, LandGuard.Use.CLAIM));
        o.guard(b, (player, at, use) -> use != LandGuard.Use.CLAIM);
        assertFalse(o.allows(null, null, LandGuard.Use.CLAIM));
        assertTrue(o.allows(null, null, LandGuard.Use.RANDOM_TELEPORT));
        o.guard(b, (player, at, use) -> { throw new IllegalStateException("broken"); });
        assertFalse(o.allows(null, null, LandGuard.Use.RANDOM_TELEPORT));
        o.unguard(b);
        assertTrue(o.allows(null, null, LandGuard.Use.CLAIM));
    }
}
