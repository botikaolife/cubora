package com.mcserver.discordbot.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CustomThemeTest {

    private static Theme.ChannelDef text(String key) {
        return new Theme.ChannelDef(key, key, Theme.Kind.TEXT, "topic", Theme.Access.PUBLIC, "");
    }

    private static final Theme BASE = new Theme("base", "Base", "d",
            List.of(new Theme.RoleDef("admin", "Admin", 1, true, true, List.of("KICK_MEMBERS")),
                    new Theme.RoleDef("member", "Member", 2, false, false, List.of())),
            List.of(new Theme.CategoryDef("main", "MAIN", Theme.Access.PUBLIC, "",
                            List.of(text("welcome"), text("general"),
                                    new Theme.ChannelDef("lounge", "Lounge", Theme.Kind.VOICE, "", Theme.Access.PUBLIC, "voice"))),
                    new Theme.CategoryDef("help", "HELP", Theme.Access.STAFF, "tickets", List.of(text("tickets")))),
            Map.of("welcome-channel", "welcome", "member-role", "member", "ticket-category", "help"));

    private static CustomTheme custom(Set<String> removed, Map<String, String> renames) {
        return new CustomTheme("base", removed, renames);
    }

    @Test
    void noChangesKeepsEverything() {
        Theme t = custom(Set.of(), Map.of()).apply(BASE);
        assertEquals("custom", t.id());
        assertEquals("Custom (Base)", t.name());
        assertEquals(BASE.roles(), t.roles());
        assertEquals(BASE.categories(), t.categories());
        assertEquals(BASE.bindings(), t.bindings());
    }

    @Test
    void removalsDropTheirBindingsAndEmptyCategories() {
        Theme t = custom(Set.of("tickets", "member"), Map.of()).apply(BASE);
        assertEquals(1, t.roles().size());
        assertEquals(1, t.categories().size());
        assertEquals(Map.of("welcome-channel", "welcome"), t.bindings());
    }

    @Test
    void removingACategoryRemovesItsChannels() {
        Theme t = custom(Set.of("main"), Map.of("general", "chat")).apply(BASE);
        assertEquals("help", t.categories().get(0).key());
        assertFalse(t.bindings().containsKey("welcome-channel"));
    }

    @Test
    void renamesFollowDiscordStyleAndKeepBindings() {
        Theme t = custom(Set.of(), Map.of("welcome", " Say Hello ", "lounge", "Chill Room", "admin", "Owner")).apply(BASE);
        assertEquals("say-hello", t.categories().get(0).channels().get(0).name());
        assertEquals("Chill Room", t.categories().get(0).channels().get(2).name());
        assertEquals("Owner", t.roles().get(0).name());
        assertEquals(List.of("KICK_MEMBERS"), t.roles().get(0).permissions());
        assertEquals("welcome", t.bindings().get("welcome-channel"));
    }

    @Test
    void clashingAndReservedNamesAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> custom(Set.of(), Map.of("member", "ADMIN")).apply(BASE));
        assertThrows(IllegalArgumentException.class, () -> custom(Set.of(), Map.of("general", "Welcome")).apply(BASE));
        assertThrows(IllegalArgumentException.class, () -> custom(Set.of(), Map.of("help", "main")).apply(BASE));
        assertThrows(IllegalArgumentException.class, () -> custom(Set.of(), Map.of("member", "@everyone")).apply(BASE));
    }

    @Test
    void aTextAndAVoiceChannelMayShareAName() {
        custom(Set.of(), Map.of("lounge", "general")).apply(BASE);
    }

    @Test
    void unusableResultsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> custom(Set.of("admin"), Map.of()).apply(BASE));
        assertThrows(IllegalArgumentException.class, () -> custom(Set.of("nope"), Map.of()).apply(BASE));
        assertThrows(IllegalArgumentException.class, () -> custom(Set.of(), Map.of("nope", "x")).apply(BASE));
        assertThrows(IllegalArgumentException.class, () -> new CustomTheme("other", Set.of(), Map.of()).apply(BASE));
    }

    @Test
    void badValuesAreRefusedUpFront() {
        assertThrows(IllegalArgumentException.class, () -> custom(Set.of(), Map.of("admin", "  ")));
        assertThrows(IllegalArgumentException.class, () -> custom(Set.of(), Map.of("admin", "a\nb")));
        assertThrows(IllegalArgumentException.class, () -> custom(Set.of(), Map.of("admin", "x".repeat(101))));
        assertThrows(IllegalArgumentException.class, () -> custom(Set.of("Bad Key"), Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new CustomTheme("custom", Set.of(), Map.of()));
    }

    @Test
    void encodeAndDecodeRoundTrip() {
        CustomTheme c = custom(Set.of("tickets", "member"), Map.of("admin", "Boss = me", "general", "chat"));
        assertEquals(c, CustomTheme.decode(c.encode()));
        CustomTheme plain = custom(Set.of(), Map.of());
        assertEquals(plain, CustomTheme.decode(plain.encode()));
    }

    @Test
    void damagedTextIsRefused() {
        for (String bad : List.of("", "remove=a", "base=base\nwhat=1", "base=base\nbase=base",
                "base=base\nremove=", "base=base\nrename.admin", "base=base\nrename.admin=a\nrename.admin=b")) {
            assertThrows(IllegalArgumentException.class, () -> CustomTheme.decode(bad));
        }
    }

    @Test
    void plannerTreatsItLikeAnyTheme() {
        SetupPlanner.Existing nothing = new SetupPlanner.Existing() {
            @Override public boolean role(String name) { return false; }
            @Override public boolean category(String name) { return false; }
            @Override public boolean channel(Theme.Kind kind, String name, String categoryName) { return false; }
        };
        SetupPlanner.Plan plan = SetupPlanner.plan(custom(Set.of("general"), Map.of()).apply(BASE), Set.of("tickets"), nothing);
        assertTrue(plan.has("welcome"));
        assertFalse(plan.has("general"));
        assertFalse(plan.has("lounge"));
    }
}
