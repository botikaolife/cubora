package com.mcserver.discordbot.linking;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Which skin the head in a Discord message shows. */
class SkinRenderTest {

    /** The made-up UUID of a server without Microsoft accounts. */
    private static UUID offline(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void withoutMicrosoftAccountsTheNameChoosesTheSkin() {
        UUID id = offline("NeverOn");
        assertEquals("https://mc-heads.net/avatar/NeverOn/64", SkinRender.avatar(id, "NeverOn", 64));
        assertEquals("https://mc-heads.net/body/NeverOn/right", SkinRender.body(id, "NeverOn"));
    }

    @Test
    void aMicrosoftAccountIsNamedByItsUuid() {
        UUID id = UUID.randomUUID();
        assertEquals("https://mc-heads.net/avatar/" + id + "/128", SkinRender.avatar(id, "Someone", 500));
    }

    @Test
    void aSkinTheServerSawComesFirst() throws Exception {
        UUID id = offline("Dressed");
        SkinRender.remember(id, URI.create("https://textures.minecraft.net/texture/0123456789abcdef0123456789abcdef").toURL());
        assertEquals("https://mc-heads.net/avatar/0123456789abcdef0123456789abcdef/16", SkinRender.avatar(id, "Dressed", 1));
    }
}
