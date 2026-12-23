package com.mcserver.discordbot.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.commands.ReplyPolicy.Surface;
import com.mcserver.discordbot.commands.ReplyPolicy.Visibility;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ReplyPolicyTest {

    private static final Set<Surface> SHARED = EnumSet.of(
            Surface.COMMAND_OUTPUT, Surface.TICKET_CLOSE, Surface.INFO_PANEL, Surface.CONFIRM_PROMPT);
    private static final Set<Surface> PRIVATE = EnumSet.of(
            Surface.COMMAND_PLACEHOLDER, Surface.ERROR, Surface.PERSONAL_RESULT, Surface.SETUP_WIZARD,
            Surface.TICKET_OPEN, Surface.BUTTON_REJECTION);

    @Test
    void everySurfaceIsClassifiedExactlyOnce() {
        for (Surface surface : Surface.values()) {
            assertTrue(SHARED.contains(surface) ^ PRIVATE.contains(surface), surface + " must be in exactly one list");
        }
        assertEquals(Surface.values().length, SHARED.size() + PRIVATE.size());
    }

    @Test
    void sharedSurfacesAreNotEphemeral() {
        for (Surface surface : SHARED) {
            assertEquals(Visibility.SHARED, ReplyPolicy.of(surface), surface.name());
            assertFalse(ReplyPolicy.isPrivate(surface), surface.name());
        }
    }

    @Test
    void privateSurfacesAreEphemeral() {
        for (Surface surface : PRIVATE) {
            assertEquals(Visibility.PRIVATE, ReplyPolicy.of(surface), surface.name());
            assertTrue(ReplyPolicy.isPrivate(surface), surface.name());
        }
    }

    @Test
    void theUisOthersCanUseAreShared() {
        // The rule "shared Discord UIs are not ephemeral by default".
        assertFalse(ReplyPolicy.isPrivate(Surface.INFO_PANEL));
        assertFalse(ReplyPolicy.isPrivate(Surface.CONFIRM_PROMPT));
        assertFalse(ReplyPolicy.isPrivate(Surface.TICKET_CLOSE));
        assertFalse(ReplyPolicy.isPrivate(Surface.COMMAND_OUTPUT));
    }

    @Test
    void refusalsAndOnePersonSessionsArePrivate() {
        assertTrue(ReplyPolicy.isPrivate(Surface.ERROR));
        assertTrue(ReplyPolicy.isPrivate(Surface.BUTTON_REJECTION));
        assertTrue(ReplyPolicy.isPrivate(Surface.SETUP_WIZARD));
        assertTrue(ReplyPolicy.isPrivate(Surface.PERSONAL_RESULT));
        assertTrue(ReplyPolicy.isPrivate(Surface.COMMAND_PLACEHOLDER));
    }
}
