package com.mcserver.discordbot.setup;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The same bot on a new Minecraft server: what Cubora built is recognised. */
class AdoptionTest {

    private final ThemeLoader.Library library = new ThemeLoader.Library(ThemeLoader.bundled(), List.of());

    /** A Discord server as a build with these answers leaves it. */
    private ServerMatch.Snapshot built(SetupChoices choices) {
        Theme theme = library.theme(choices);
        List<ServerMatch.Thing> things = new ArrayList<>();
        int id = 1;
        for (Theme.RoleDef r : theme.roles()) things.add(new ServerMatch.Thing("r" + id++, SetupPlanner.Type.ROLE, r.name(), null));
        for (Theme.CategoryDef c : theme.categories()) {
            String parent = "c" + id++;
            things.add(new ServerMatch.Thing(parent, SetupPlanner.Type.CATEGORY, c.name(), null));
            for (Theme.ChannelDef d : c.channels()) {
                things.add(new ServerMatch.Thing("ch-" + d.key(), d.kind() == Theme.Kind.VOICE ? SetupPlanner.Type.VOICE : SetupPlanner.Type.TEXT, d.name(), parent));
            }
        }
        return new ServerMatch.Snapshot(things, 0, 5);
    }

    @Test
    void everythingIsFoundAndNothingIsNew() {
        SetupChoices original = new SetupSession("t", "g", null).choices.withAudience(Blueprint.Audience.COMMUNITY)
                .withSize(Blueprint.Size.MEDIUM).withUses(Blueprint.Audience.COMMUNITY.usualUses());
        Adoption.Found found = Adoption.match(library, built(original));
        assertEquals(original.audience(), found.choices().audience());
        assertEquals(original.size(), found.choices().size());
        assertEquals(original.uses(), found.choices().uses());
        assertEquals(original.look(), found.choices().look());
        assertEquals(0, found.plan().toCreate());
        assertTrue(found.result().ids().containsKey("tickets"));
    }

    @Test
    void anOrdinaryServerIsNotTakenForOne() {
        ServerMatch.Snapshot plain = new ServerMatch.Snapshot(List.of(
                new ServerMatch.Thing("1", SetupPlanner.Type.TEXT, "general", null),
                new ServerMatch.Thing("2", SetupPlanner.Type.TEXT, "memes", null)), 0, 9);
        assertFalse(Adoption.looksBuilt(library, plain, Set.of()));
        assertFalse(Adoption.looksBuilt(library, plain, new LinkedHashSet<>(List.of("1", "2"))));
    }

    @Test
    void theLockedChannelsAreKnownByName() {
        assertEquals(SetupService.ADDRESS_CHANNEL, Adoption.infoKey("📍 IP: play.example.com"));
        assertEquals(SetupService.PLAYERS_CHANNEL, Adoption.infoKey("🔴 Offline"));
        assertNull(Adoption.infoKey("Voice I"));
    }
}
