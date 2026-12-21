package com.mcserver.discordbot.linking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LinkPromptTest {

    @Test
    void newPlayerIsPromptedUntilTheySkip() {
        try (Database db = Database.openInMemory()) {
            LinkStore links = new LinkStore(db);
            LinkPromptStore prompts = new LinkPromptStore(db);
            UUID uuid = UUID.randomUUID();

            assertTrue(prompts.shouldPrompt(links, uuid));
            prompts.skip(uuid);
            assertTrue(prompts.isSkipped(uuid));
            assertFalse(prompts.shouldPrompt(links, uuid));
            prompts.skip(uuid); // skipping twice must not blow up on the primary key
            assertFalse(prompts.shouldPrompt(links, uuid));
        }
    }

    @Test
    void runningLinkAgainClearsTheSkip() {
        try (Database db = Database.openInMemory()) {
            LinkStore links = new LinkStore(db);
            LinkPromptStore prompts = new LinkPromptStore(db);
            UUID uuid = UUID.randomUUID();

            prompts.skip(uuid);
            prompts.clearSkip(uuid);
            assertTrue(prompts.shouldPrompt(links, uuid));
        }
    }

    @Test
    void linkedPlayersAreNeverPrompted() {
        try (Database db = Database.openInMemory()) {
            LinkStore links = new LinkStore(db);
            LinkPromptStore prompts = new LinkPromptStore(db);
            UUID uuid = UUID.randomUUID();

            links.redeemDiscordCode(links.createDiscordCode("123"), uuid, "Steve");
            assertFalse(prompts.shouldPrompt(links, uuid));

            links.unlink(uuid);
            assertTrue(prompts.shouldPrompt(links, uuid), "once unlinked (and not skipped) they can be asked again");
        }
    }

    @Test
    void skipSurvivesReopeningTheDatabaseFile() throws Exception {
        java.io.File file = java.io.File.createTempFile("minecord-test", ".db");
        file.deleteOnExit();
        UUID uuid = UUID.randomUUID();
        try (Database db = Database.open(file)) {
            new LinkPromptStore(db).skip(uuid);
        }
        try (Database db = Database.open(file)) {
            assertTrue(new LinkPromptStore(db).isSkipped(uuid));
        }
    }

    @Test
    void argumentParsing() {
        assertEquals(LinkPrompt.Action.START, LinkPrompt.parse(new String[0]));
        assertEquals(LinkPrompt.Action.SKIP, LinkPrompt.parse(new String[] {"skip"}));
        assertEquals(LinkPrompt.Action.SKIP, LinkPrompt.parse(new String[] {" SKIP "}));
        assertEquals(LinkPrompt.Action.REDEEM, LinkPrompt.parse(new String[] {"123456"}));
        assertEquals(LinkPrompt.Action.REDEEM, LinkPrompt.parse(new String[] {"skipper"}));
    }
}
