package com.mcserver.discordbot.linking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LinkFlowTest {

    @Test
    void discordIssuedCodeLinksOnceAndIsSingleUse() {
        try (Database db = Database.openInMemory()) {
            LinkStore links = new LinkStore(db);
            UUID uuid = UUID.randomUUID();

            String code = links.createDiscordCode("123");
            assertEquals("123", links.redeemDiscordCode(code, uuid, "Steve"));
            assertEquals(uuid, links.getUuidByDiscordId("123"));
            assertEquals("123", links.getDiscordId(uuid));
            assertEquals("Steve", links.getUsername(uuid));

            assertNull(links.redeemDiscordCode(code, uuid, "Steve"), "a code only works once");
        }
    }

    @Test
    void minecraftIssuedCodesDoNotWorkAsDiscordCodes() {
        try (Database db = Database.openInMemory()) {
            LinkStore links = new LinkStore(db);
            UUID uuid = UUID.randomUUID();
            String mcCode = links.createLinkCode(uuid);
            // redeeming it as a Discord-issued code must fail (unless the random codes collide, which they cannot: none issued)
            assertNull(links.redeemDiscordCode(mcCode, uuid, "Steve"));
            assertEquals(uuid, links.redeemCode(mcCode, "456"));
        }
    }

    @Test
    void wrongInGameCodesGetRateLimited() {
        try (Database db = Database.openInMemory()) {
            LinkStore links = new LinkStore(db);
            UUID uuid = UUID.randomUUID();
            assertFalse(links.isRateLimited(uuid.toString()));
            for (int i = 0; i < 5; i++) {
                assertNull(links.redeemDiscordCode("000000", uuid, "Steve"));
            }
            assertTrue(links.isRateLimited(uuid.toString()));
        }
    }

    @Test
    void minecraftNameFollowsLinkRenameAndUnlink() {
        try (Database db = Database.openInMemory()) {
            LinkStore links = new LinkStore(db);
            UUID uuid = UUID.randomUUID();

            assertNull(links.getMinecraftNameByDiscordId("123"), "not linked yet (and cached as such)");

            links.redeemDiscordCode(links.createDiscordCode("123"), uuid, "Steve");
            assertEquals("Steve", links.getMinecraftNameByDiscordId("123"), "linking must invalidate the cached miss");

            links.recordPlayer(uuid, "Alex");
            assertEquals("Alex", links.getMinecraftNameByDiscordId("123"), "a rename must invalidate the cache");

            links.unlink(uuid);
            assertNull(links.getMinecraftNameByDiscordId("123"), "unlinking must invalidate the cache");
        }
    }
}
