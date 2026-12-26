package com.mcserver.discordbot.game.skin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.io.IOException;

class SkinSourceTest {

    @Test
    void onlyNamesOfAccountsAreAskedFor() {
        assertTrue(SkinSource.possible("Some_Player1"));
        for (String no : new String[] {"ab", ".Bedrock", "a/../b", "seventeen_letters", "name?x=1"}) assertFalse(SkinSource.possible(no), no);
    }

    @Test
    void readsWhatMojangAnswers() throws IOException {
        String id = "0123456789abcdef0123456789abcdef";
        assertEquals(id, SkinSource.id("{\"id\":\"" + id + "\",\"name\":\"x\"}"));
        assertNull(SkinSource.id("{\"id\":\"../x\"}"));
        assertThrows(IOException.class, () -> SkinSource.id("<html>"));
        assertEquals(new SkinSource.Skin("v", "s"), SkinSource.skin("{\"properties\":[{\"name\":\"textures\",\"value\":\"v\",\"signature\":\"s\"}]}"));
        assertSame(SkinSource.Skin.NONE, SkinSource.skin("{\"properties\":[{\"name\":\"textures\",\"value\":\"v\"}]}"), "nobody would see it without a signature");
        assertSame(SkinSource.Skin.NONE, SkinSource.skin("{}"));
    }
}
