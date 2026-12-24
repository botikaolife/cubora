package com.mcserver.discordbot.game.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.game.hook.HooksWiring;
import java.util.List;
import org.junit.jupiter.api.Test;

class CheckupTest {

    private static final long NOW = 2_000_000;

    private static Checkup.Facts facts(String version, String game, Checkup.Bot bot, boolean online, boolean proxy, long backup, String database, List<String> failed, List<HooksWiring.State> plugins) {
        return new Checkup.Facts(version, game, 21, bot, false, online, proxy, false, true, backup, database, 50_000, 4096, 1, true, false, failed, plugins, List.of(), NOW);
    }

    private static long count(List<Checkup.Finding> all, Checkup.Level level) {
        return all.stream().filter(f -> f.level() == level).count();
    }

    @Test
    void aHealthyServerHasNothingToFix() {
        List<Checkup.Finding> all = Checkup.of(facts("1.0.0", "1.21.11", Checkup.Bot.CONNECTED, true, false, NOW - 60, null, List.of(), List.of()));
        assertEquals(all.size(), count(all, Checkup.Level.GOOD), all.toString());
        assertEquals("Nothing has to be fixed, 0 to look at.", Doctor.summary(all));
    }

    @Test
    void namesWhatIsWrongAndWhatToDo() {
        List<Checkup.Finding> all = Checkup.of(facts("1.0.0-SNAPSHOT", "1.19.4", Checkup.Bot.CONNECTING, false, false, NOW - 30 * 86_400, "row 5 missing", List.of("economy (no)"),
                List.of(new HooksWiring.State("vault", "Vault", true, "Vault 1.7", false, "Vault 1.7 does not fit"), new HooksWiring.State("luckperms", "LuckPerms", false, "LuckPerms 5.4", false, null),
                        new HooksWiring.State("regions", "WorldGuard", false, null, false, null))));
        assertEquals(7, count(all, Checkup.Level.FIX), all.toString());
        assertEquals(2, count(all, Checkup.Level.NOTE), all.toString());
        for (Checkup.Finding f : all) if (f.level() != Checkup.Level.GOOD) assertTrue(!f.fix().isEmpty(), f.text());
    }

    @Test
    void aProxyMayCheckTheAccounts() {
        List<Checkup.Finding> all = Checkup.of(facts("1.0.0", "26.4.1", Checkup.Bot.NO_TOKEN, false, true, NOW, null, List.of(), List.of()));
        assertEquals(0, count(all, Checkup.Level.FIX), all.toString());
        assertEquals(3, count(all, Checkup.Level.NOTE), all.toString());
    }

    @Test
    void comparesVersionsByNumber() {
        assertTrue(Checkup.compare("1.20.1", "1.9") > 0);
        assertTrue(Checkup.compare("26.3", "1.21.11") > 0);
        assertEquals(0, Checkup.compare("1.21", "1.21.0"));
    }
}
