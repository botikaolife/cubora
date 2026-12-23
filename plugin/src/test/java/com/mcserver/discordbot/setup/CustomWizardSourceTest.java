package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Reads {@code SetupCommand.java} (no JDA needed): every component of the custom layout screens is built and handled. */
class CustomWizardSourceTest {

    private static String source() throws IOException {
        for (String root : new String[] {"src/main/java", "plugin/src/main/java"}) {
            Path p = Path.of(root, "com/mcserver/discordbot/setup/SetupCommand.java");
            if (Files.exists(p)) return Files.readString(p);
        }
        throw new IOException("SetupCommand.java not found");
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) n++;
        return n;
    }

    @Test
    void everyEditButtonIsBuiltAndHandled() throws IOException {
        String src = source();
        for (String action : List.of("toggle", "rename", "clearname", "prev", "next", "reset", "forget", "save", "discard")) {
            assertTrue(count(src, "EDIT + \"" + action + "\"") >= 1, "button id " + action + " is built");
            assertTrue(src.contains("case \"" + action + "\""), "button " + action + " has a handler");
        }
    }

    @Test
    void itemSelectAndRenameModalAreBuiltAndHandled() throws IOException {
        String src = source();
        assertEquals(2, count(src, "EDIT + \"item\""), "built in the edit screen and handled in the select listener");
        assertEquals(3, count(src, "EDIT + \"rename\""), "the button, the modal it opens and the modal listener");
        assertTrue(src.contains("public void onModalInteraction(ModalInteractionEvent event)"));
        assertTrue(src.contains("Modal.create(EDIT + \"rename\""));
    }

    @Test
    void customizeIsOnThePreviewAndHandled() throws IOException {
        String src = source();
        assertEquals(2, count(src, "P + \":customize\""));
    }

    @Test
    void savingGoesThroughTheValidatedDraftOnly() throws IOException {
        String src = source();
        assertTrue(src.contains("service.customThemes().save(guild.getId(), editor.toCustomTheme())"));
        assertEquals(1, count(src, "customThemes().save("), "nothing else may save a layout");
        assertTrue(src.contains("withDisabled(preview.problem() != null || editor.isUnchanged())"), "the Save button is off for a draft that would not build");
    }

    @Test
    void everyReplyUsesThePolicyAndSessionsStayAlive() throws IOException {
        String src = source();
        assertFalse(src.contains("setEphemeral(true)"));
        assertFalse(src.contains("setEphemeral(false)"));
        assertTrue(src.contains("private static void touch(Session session)"));
        assertEquals(4, count(src, "touch(session)"), "editor open, item pick, button, modal");
    }

    @Test
    void everySelectOptionDescriptionIsFitted() throws IOException {
        String src = source();
        assertEquals(count(src, ".withDescription("), count(src, "SlashText.fit("));
    }

    @Test
    void customLayoutIsOnlyOfferedWhenOneIsSaved() throws IOException {
        String src = source();
        assertTrue(src.contains("if (service.customThemes().has(guild.getId())) {\n            menu.addOptions(SelectOption.of(\"Custom layout\", CustomTheme.ID)"));
    }
}
