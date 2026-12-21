package com.mcserver.discordbot.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.LevelingStore;
import com.mcserver.discordbot.util.ModerationStore;
import com.mcserver.discordbot.util.SettingsStore;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StoresTest {

    private Database db;

    @BeforeEach
    void open() {
        db = Database.openInMemory();
    }

    @AfterEach
    void close() {
        db.close();
    }

    // ---- leveling

    @Test
    void xpAccumulatesAndRespectsCooldown() {
        LevelingStore store = new LevelingStore(db);
        LevelingStore.LevelUpResult first = store.addXpIfOffCooldown("g", "u", 15, 60);
        assertNotNull(first);
        assertEquals(15, first.totalXp());
        assertNull(store.addXpIfOffCooldown("g", "u", 15, 60), "second message is inside the cooldown");
        assertEquals(15, store.getXp("g", "u"));
    }

    @Test
    void zeroCooldownAllowsEveryMessageAndReportsLevelUps() {
        LevelingStore store = new LevelingStore(db);
        LevelingStore.LevelUpResult result = null;
        for (int i = 0; i < 11; i++) result = store.addXpIfOffCooldown("g", "u", 15, 0); // 165 XP; level 1 starts at 155
        assertEquals(165, store.getXp("g", "u"));
        assertEquals(1, store.getLevel("g", "u"));
        assertEquals(1, result.newLevel());
    }

    @Test
    void leaderboardIsSortedPerGuild() {
        LevelingStore store = new LevelingStore(db);
        store.addXpIfOffCooldown("g", "low", 10, 0);
        store.addXpIfOffCooldown("g", "high", 500, 0);
        store.addXpIfOffCooldown("other", "elsewhere", 9999, 0);
        List<Map.Entry<String, Long>> top = store.getLeaderboard("g", 10);
        assertEquals(2, top.size());
        assertEquals("high", top.get(0).getKey());
        assertEquals("low", top.get(1).getKey());
        assertEquals(1, store.getLeaderboard("g", 1).size());
    }

    // ---- moderation

    @Test
    void moderationHistoryAndRevokedWarnings() {
        ModerationStore store = new ModerationStore(db);
        store.addEntry("g", "u", "WARN", "spam", "Mod");
        store.addEntry("g", "u", "KICK", "again", "Mod");
        List<Map<?, ?>> all = store.addEntry("g", "u", "WARN", "spam 2", "Mod");
        assertEquals(3, all.size());
        assertEquals("WARN", all.get(0).get("type"));
        assertEquals("Mod", all.get(0).get("moderator"));
        assertNotNull(all.get(0).get("date"));

        assertEquals(2, store.getEntriesByType("g", "u", "warn").size());
        assertEquals(2, store.clearEntriesByType("g", "u", "WARN"));
        assertEquals(0, store.getEntriesByType("g", "u", "WARN").size());
        assertEquals(1, store.getEntries("g", "u").size(), "the kick stays");
        assertEquals(0, store.clearEntriesByType("g", "u", "WARN"), "already revoked");

        // revoked rows are kept as an audit trail
        assertEquals(3, db.queryOne("SELECT COUNT(*) FROM mod_actions", r -> r.getInt(1)).intValue());
    }

    @Test
    void moderationHistoryIsPerGuildAndUser() {
        ModerationStore store = new ModerationStore(db);
        store.addEntry("g1", "u", "WARN", "x", "Mod");
        assertEquals(0, store.getEntries("g2", "u").size());
        assertEquals(0, store.getEntries("g1", "someone-else").size());
    }

    // ---- settings

    @Test
    void settingsRoundTripAndResolverFallback() {
        SettingsStore settings = new SettingsStore(db);
        assertNull(settings.get("g", "report-channel-id"));
        assertEquals("fallback", settings.get("g", "report-channel-id", "fallback"));

        var resolver = settings.resolver("report-channel-id", () -> "from-config");
        assertEquals("from-config", resolver.apply("g"));

        settings.set("g", "report-channel-id", "111");
        settings.set("g", "report-channel-id", "222"); // overwrite
        assertEquals("222", settings.get("g", "report-channel-id"));
        assertEquals("222", resolver.apply("g"));
        assertEquals("from-config", resolver.apply("other-guild"));

        settings.remove("g", "report-channel-id");
        assertEquals("from-config", resolver.apply("g"));
    }

    // ---- linking

    @Test
    void linkCodeRedeemsOnceAndLinksBothWays() {
        LinkStore links = new LinkStore(db);
        UUID player = UUID.randomUUID();
        links.recordPlayer(player, "Steve");

        String code = links.createLinkCode(player);
        assertEquals(6, code.length());
        assertEquals(player, links.redeemCode(code, "123456789012345678"));
        assertNull(links.redeemCode(code, "123456789012345678"), "codes are single-use");

        assertEquals(player, links.getUuidByDiscordId("123456789012345678"));
        assertEquals(player, links.getUuidByUsername("steve"), "username lookup ignores case");
        assertEquals("Steve", links.getUsername(player));

        links.unlink(player);
        assertNull(links.getUuidByDiscordId("123456789012345678"));
    }

    @Test
    void linkingIsOneToOne() {
        LinkStore links = new LinkStore(db);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        links.redeemCode(links.createLinkCode(first), "discord-1");
        links.redeemCode(links.createLinkCode(second), "discord-1"); // same Discord account, new player
        assertEquals(second, links.getUuidByDiscordId("discord-1"));
        assertEquals(1, db.queryOne("SELECT COUNT(*) FROM links", r -> r.getInt(1)).intValue());

        links.redeemCode(links.createLinkCode(second), "discord-2"); // same player, new Discord account
        assertNull(links.getUuidByDiscordId("discord-1"));
        assertEquals(second, links.getUuidByDiscordId("discord-2"));
    }

    @Test
    void renamedPlayerKeepsOneRowAndNewestNameWins() {
        LinkStore links = new LinkStore(db);
        UUID player = UUID.randomUUID();
        links.recordPlayer(player, "OldName");
        links.recordPlayer(player, "NewName");
        assertEquals("NewName", links.getUsername(player));
        assertEquals(1, db.queryOne("SELECT COUNT(*) FROM players", r -> r.getInt(1)).intValue());
    }

    @Test
    void wrongCodesAreRateLimited() {
        LinkStore links = new LinkStore(db);
        assertFalse(links.isRateLimited("d"));
        for (int i = 0; i < 5; i++) assertNull(links.redeemCode("000000", "d"));
        assertTrue(links.isRateLimited("d"));
        assertFalse(links.isRateLimited("someone-else"));
    }

    @Test
    void findAnyAndRemoveOthersSupportPluginWideSettings() {
        SettingsStore settings = new SettingsStore(db);
        assertNull(settings.findAny("bridge.channel-id"));

        settings.set("guildA", "bridge.channel-id", "111");
        settings.set("guildB", "bridge.channel-id", "222");
        assertNotNull(settings.findAny("bridge.channel-id"));

        settings.removeOthers("bridge.channel-id", "guildB");
        assertNull(settings.get("guildA", "bridge.channel-id"));
        assertEquals("222", settings.get("guildB", "bridge.channel-id"));
        assertEquals("222", settings.findAny("bridge.channel-id"));
    }
}
