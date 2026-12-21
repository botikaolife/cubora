package com.mcserver.discordbot.guild;

import com.mcserver.discordbot.commands.SlashText;
import com.mcserver.discordbot.support.SettingsAccess;
import net.dv8tion.jda.api.Permission;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuildSettingsTest {

    static final class Memory implements SettingsAccess {
        final Map<String, String> values = new HashMap<>();
        @Override public String get(String guildId, String key) { return values.get(guildId + "|" + key); }
        @Override public void set(String guildId, String key, String value) { values.put(guildId + "|" + key, value); }
        @Override public void remove(String guildId, String key) { values.remove(guildId + "|" + key); }
    }

    @Test
    void aModuleWorksOnlyWhenRunningAndNotSwitchedOffInThatServer() {
        Set<String> running = new HashSet<>(Set.of("giveaways"));
        Memory store = new Memory();
        GuildModules m = new GuildModules(running::contains, store).module("giveaways", "Giveaways", "giveaway")
                .module("voice", "Voice rooms", "voice");
        assertTrue(m.isOn("1", "giveaways"));
        assertFalse(m.isOn("1", "voice"), "off for the whole plugin");
        m.setAllowed("1", "giveaways", false);
        assertFalse(m.isOn("1", "giveaways"));
        assertTrue(m.isOn("2", "giveaways"), "another server is not affected");
        assertFalse(m.commandAllowed("1", "giveaway"));
        assertTrue(m.commandAllowed("1", "ban"), "core commands are always allowed");
        assertEquals("off in this server", m.describe("1", "giveaways"));
        assertEquals("off for the whole plugin (owner: /settings)", m.describe("1", "voice"));
        m.setAllowed("1", "giveaways", true);
        assertTrue(m.isOn("1", "giveaways"));
        assertTrue(store.values.isEmpty(), "switching back on leaves no row behind");
        assertEquals(List.of("giveaways", "voice"), m.modules());
        assertEquals("voice", m.moduleOf("voice"));
    }

    @Test
    void guildConfigReadsTypedValuesSafely() {
        Memory store = new Memory();
        GuildConfig c = new GuildConfig(store);
        store.set("1", "n", "500");
        assertEquals(100, c.number("1", "n", 5, 0, 100), "clamped");
        store.set("1", "n", "abc");
        assertEquals(5, c.number("1", "n", 5, 0, 100));
        store.set("1", "ids", "123456789012345678, nope, 123456789012345678,223456789012345678");
        assertEquals(List.of("123456789012345678", "223456789012345678"), c.ids("1", "ids"));
        assertEquals("", c.id("1", "missing"));
        store.set("1", "id", "not-an-id");
        assertEquals("", c.id("1", "id"));
        c.setList("1", "list", List.of("a", "b c"));
        assertEquals(List.of("a", "b c"), c.list("1", "list"));
        c.set("1", "list", "");
        assertTrue(c.list("1", "list").isEmpty());
        assertTrue(c.flag("1", "flag", true));
        c.setFlag("1", "flag", false);
        assertFalse(c.flag("1", "flag", true));
        c.fallback("legacy", () -> "323456789012345678");
        assertEquals("323456789012345678", c.id("9", "legacy"), "config.yml fallback when nothing is stored");
        store.set("9", "legacy", "423456789012345678");
        assertEquals("423456789012345678", c.id("9", "legacy"), "a stored value wins");
    }

    @Test
    void communityModulesFitDiscordAndOwnNativeCommands() {
        Set<String> ids = new HashSet<>();
        for (CommunityModules.Def d : CommunityModules.ALL) {
            assertTrue(ids.add(d.id()), "duplicate " + d.id());
            assertTrue(d.description().length() <= 100, d.id());
            assertFalse(d.commands().isEmpty(), d.id());
            for (String c : d.commands()) assertTrue(SlashText.NATIVE_COMMANDS.contains(c), c + " must be a native slash command");
            assertTrue(d.botPermissions().contains(Permission.MESSAGE_SEND));
            assertFalse(d.botPermissions().contains(Permission.ADMINISTRATOR), "least privilege: " + d.id());
        }
        assertEquals(14, CommunityModules.ALL.size());
        assertEquals(EnumSet.of(Permission.MANAGE_ROLES), CommunityModules.missing(EnumSet.of(Permission.MANAGE_ROLES, Permission.MESSAGE_SEND),
                EnumSet.of(Permission.MESSAGE_SEND)));
        assertTrue(CommunityModules.missing(EnumSet.of(Permission.MANAGE_ROLES), EnumSet.of(Permission.ADMINISTRATOR)).isEmpty());
        assertNull(CommunityModules.find("nope"));
    }

    @Test
    void componentIdsAreOursAndFitDiscord() {
        assertEquals("mc:ticket:claim:5", Interactions.id("ticket", "claim", 5));
        String[] parts = Interactions.parse("mc:ticket:claim:5");
        assertEquals("ticket", parts[1]);
        assertEquals("5", parts[3]);
        assertNull(Interactions.parse("mcconfirm:abc:yes"), "the confirmation buttons are not ours");
        assertNull(Interactions.parse("setup:next"));
        assertThrows(IllegalArgumentException.class, () -> Interactions.id("x", "a".repeat(100)));
    }

    @Test
    void selfServiceRolesNeverCarryStaffPower() {
        assertEquals(Permission.ADMINISTRATOR, RoleSafety.dangerous(EnumSet.of(Permission.ADMINISTRATOR)));
        assertEquals(Permission.BAN_MEMBERS, RoleSafety.dangerous(EnumSet.of(Permission.MESSAGE_SEND, Permission.BAN_MEMBERS)));
        assertNull(RoleSafety.dangerous(EnumSet.of(Permission.MESSAGE_SEND, Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT)));
    }
}
