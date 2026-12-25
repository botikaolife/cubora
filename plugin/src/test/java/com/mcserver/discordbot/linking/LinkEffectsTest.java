package com.mcserver.discordbot.linking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LinkEffectsTest {

    @Test
    void skinUrlsUseTheUuidAndClampTheSize() {
        UUID id = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        assertEquals("https://mc-heads.net/body/069a79f4-44e9-4726-a5be-fca90e38aaf5/right", SkinRender.body(id, "Notch"));
        assertTrue(SkinRender.avatar(id, "Notch", 9999).endsWith("/128"));
        assertTrue(SkinRender.avatar(id, "Notch", 1).endsWith("/16"));
    }

    @Test
    void takingOverAPlayerReportsTheDisplacedDiscordAccount() {
        try (Database db = Database.openInMemory()) {
            LinkStore store = new LinkStore(db);
            UUID player = UUID.randomUUID();

            store.redeemCode(store.createLinkCode(player), "discord-A");
            assertTrue(store.drainDisplaced().isEmpty(), "first link displaces nobody");

            store.redeemCode(store.createLinkCode(player), "discord-B");
            assertEquals(Set.of("discord-A"), store.drainDisplaced());
            assertTrue(store.drainDisplaced().isEmpty(), "reported only once");
            assertEquals(List.of("discord-B"), store.allLinkedDiscordIds());
        }
    }

    @org.junit.jupiter.api.Test
    void aKnownSkinIsNamedByItsOwnIdAlsoWithoutAMicrosoftAccount() throws Exception {
        UUID madeUp = UUID.nameUUIDFromBytes("OfflinePlayer:Someone".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(SkinRender.avatar(madeUp, "Someone", 128).contains("/avatar/Someone/"));
        String id = "1a4af718455d4aab528e7a61f86fa25e6a369d1768dcb13f7df319a713eb810b";
        assertTrue(SkinRender.remember(madeUp, new java.net.URL("http://textures.minecraft.net/texture/" + id)));
        assertEquals("https://mc-heads.net/avatar/" + id + "/128", SkinRender.avatar(madeUp, "Someone", 128));
        assertEquals("https://mc-heads.net/body/" + id + "/right", SkinRender.body(madeUp, "Someone"));
        assertTrue(!SkinRender.remember(UUID.randomUUID(), null));
    }
}
