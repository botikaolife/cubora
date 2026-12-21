package com.mcserver.discordbot.community;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.util.SettingsStore;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CommunityTest {

    @Test
    void placeholdersAreFilledAndUnknownOnesStayVisible() {
        Map<String, String> values = Map.of("mention", "@Steve", "count", "42");
        assertEquals("Hi @Steve, #42\n{typo}", Placeholders.render("Hi {mention}, #{count}\\n{typo}", values));
        assertEquals("Hi @Steve", Placeholders.render("Hi {MENTION}", values));
        assertEquals("", Placeholders.render(null, values));
        assertEquals("open { brace", Placeholders.render("open { brace", values));
    }

    @Test
    void welcomeIsOffUntilConfiguredAndUsesDefaultText() {
        try (Database db = Database.openInMemory()) {
            CommunitySettings s = new CommunitySettings(new SettingsStore(db));
            CommunitySettings.Message welcome = s.message("g", CommunitySettings.WELCOME);
            assertFalse(welcome.enabled());
            assertFalse(welcome.usable());
            assertEquals(CommunitySettings.DEFAULT_WELCOME, welcome.template());
            assertTrue(welcome.linkHint());
            assertFalse(s.message("g", CommunitySettings.GOODBYE).linkHint());

            s.setChannel("g", CommunitySettings.WELCOME, "123456789012345678");
            s.setEnabled("g", CommunitySettings.WELCOME, true);
            s.setTemplate("g", CommunitySettings.WELCOME, "Hey {name}");
            s.setEmbed("g", CommunitySettings.WELCOME, true);
            welcome = s.message("g", CommunitySettings.WELCOME);
            assertTrue(welcome.usable());
            assertTrue(welcome.embed());
            assertEquals("Hey {name}", welcome.template());

            s.resetTemplate("g", CommunitySettings.WELCOME);
            assertEquals(CommunitySettings.DEFAULT_WELCOME, s.message("g", CommunitySettings.WELCOME).template());
        }
    }

    @Test
    void autoroleChoosesByBotAndRespectsExclusionsAndSwitch() {
        try (Database db = Database.openInMemory()) {
            CommunitySettings s = new CommunitySettings(new SettingsStore(db));
            assertEquals("", AutoRoleRules.pick(s.autoRole("g"), "u", false), "off by default");

            s.setMemberRole("g", "111");
            s.setBotRole("g", "222");
            s.setExcluded("g", Set.of("banned-user"));
            s.setAutoRoleEnabled("g", true);
            CommunitySettings.AutoRole cfg = s.autoRole("g");
            assertEquals("111", AutoRoleRules.pick(cfg, "u", false));
            assertEquals("222", AutoRoleRules.pick(cfg, "bot", true));
            assertEquals("", AutoRoleRules.pick(cfg, "banned-user", false));

            s.setBotRole("g", "");
            assertEquals("", AutoRoleRules.pick(s.autoRole("g"), "bot", true));
        }
    }

    @Test
    void idListsParseCleanly() {
        assertEquals(Set.of("1", "2"), AutoRoleRules.parseIds(" 1, ,2,1 "));
        assertTrue(AutoRoleRules.parseIds(null).isEmpty());
    }
}
