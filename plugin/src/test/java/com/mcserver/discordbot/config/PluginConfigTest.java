package com.mcserver.discordbot.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PluginConfigTest {

    /** Map-backed config: keys are full dotted paths. */
    private static final class MapSource implements ConfigSource {
        final Map<String, Object> values = new HashMap<>();

        MapSource with(String key, Object value) {
            values.put(key, value);
            return this;
        }

        @Override public String getString(String path, String def) {
            Object v = values.get(path);
            return v == null ? def : String.valueOf(v);
        }

        @Override public boolean getBoolean(String path, boolean def) {
            Object v = values.get(path);
            return v == null ? def : (Boolean) v;
        }

        @Override public long getLong(String path, long def) {
            Object v = values.get(path);
            return v == null ? def : ((Number) v).longValue();
        }

        @Override @SuppressWarnings("unchecked")
        public List<String> getStringList(String path) {
            Object v = values.get(path);
            return v == null ? List.of() : (List<String>) v;
        }
    }

    @Test
    void emptyConfigGivesDefaultsWithoutWarnings() {
        List<String> warnings = new ArrayList<>();
        PluginConfig c = PluginConfig.from(new MapSource(), warnings::add);
        assertTrue(warnings.isEmpty());
        assertEquals("!", c.prefix());
        assertTrue(c.prefixCommands());
        assertTrue(c.leveling());
        assertEquals(15, c.xpPerMessage());
        assertEquals(60, c.xpCooldownSeconds());
        assertEquals("", c.bridgeChannelId());
        assertFalse(c.hasToken());
        assertTrue(c.promptOnJoin());
    }

    @Test
    void tokenPlaceholderIsNotAToken() {
        assertFalse(PluginConfig.from(new MapSource().with("token", PluginConfig.TOKEN_PLACEHOLDER), w -> { }).hasToken());
        assertTrue(PluginConfig.from(new MapSource().with("token", " abc.def.ghi "), w -> { }).hasToken());
    }

    @Test
    void aTokenFromTheEnvironmentWins() {
        assertEquals("env.token", PluginConfig.from(new MapSource().with("token", "file.token"), " env.token ", w -> { }).token());
        assertEquals("file.token", PluginConfig.from(new MapSource().with("token", "file.token"), " ", w -> { }).token());
    }

    @Test
    void badValuesFallBackAndWarn() {
        List<String> warnings = new ArrayList<>();
        PluginConfig c = PluginConfig.from(new MapSource()
                .with("prefix", "has space")
                .with("leveling.xp-per-message", 0)
                .with("leveling.cooldown-seconds", -5)
                .with("bridge.channel-id", "#general")
                .with("report-channel-id", "123456789012345678"), warnings::add);
        assertEquals("!", c.prefix());
        assertEquals(15, c.xpPerMessage());
        assertEquals(60, c.xpCooldownSeconds());
        assertEquals("", c.bridgeChannelId());
        assertEquals("123456789012345678", c.reportChannelId());
        assertEquals(3, warnings.size());
    }

    @Test
    void disabledCommandsAreNormalisedAndFeatureFlagsRead() {
        PluginConfig c = PluginConfig.from(new MapSource()
                .with("disabled-commands", List.of(" MassBan ", "", "meme"))
                .with("features.prefix-commands", false)
                .with("features.leveling", false), w -> { });
        assertTrue(c.isDisabled("massban"));
        assertTrue(c.isDisabled("MEME"));
        assertFalse(c.isDisabled("ban"));
        assertFalse(c.prefixCommands());
        assertFalse(c.leveling());
    }

    @Test
    void serverAdminDefaultsAreDenyAll() {
        PluginConfig c = PluginConfig.from(new MapSource(), w -> { });
        assertTrue(c.helperRoleIds().isEmpty());
        assertTrue(c.adminRoleIds().isEmpty());
        assertTrue(c.ownerUserIds().isEmpty());
        assertFalse(c.allowConsole());
        assertEquals("", c.logChannelId());
    }

    @Test
    void serverAdminIdsAreValidated() {
        List<String> warnings = new ArrayList<>();
        PluginConfig c = PluginConfig.from(new MapSource()
                .with("server-admin.helper-role-ids", List.of("123456789012345678", " 223456789012345678 ", "", "nope"))
                .with("server-admin.owner-user-ids", List.of("323456789012345678"))
                .with("server-admin.log-channel-id", "#logs"), warnings::add);
        assertEquals(java.util.Set.of("123456789012345678", "223456789012345678"), c.helperRoleIds());
        assertEquals(java.util.Set.of("323456789012345678"), c.ownerUserIds());
        assertEquals("", c.logChannelId());
        assertEquals(2, warnings.size());
    }

    @Test
    void newSectionsHaveSafeDefaults() {
        List<String> warnings = new ArrayList<>();
        PluginConfig c = PluginConfig.from(new MapSource(), warnings::add);
        assertTrue(warnings.isEmpty());
        assertEquals("", c.linkedRoleId());
        assertTrue(c.linkedSkinRender());
        assertTrue(c.pvpDefaultEnabled());
        assertEquals(30, c.pvpToggleCooldownSeconds());
        assertTrue(c.pvpActionBar());
        assertTrue(c.firstRunDm());
        assertTrue(c.autoBuild());
        assertTrue(c.playerHeads());
    }

    @Test
    void newSectionsAreReadAndBadValuesFallBack() {
        List<String> warnings = new ArrayList<>();
        PluginConfig c = PluginConfig.from(new MapSource()
                .with("linked.role-id", "123456789012345678")
                .with("pvp.default-enabled", false)
                .with("pvp.toggle-cooldown-seconds", 5)
                .with("setup.first-run-dm", false), warnings::add);
        assertEquals("123456789012345678", c.linkedRoleId());
        assertFalse(c.pvpDefaultEnabled());
        assertEquals(5, c.pvpToggleCooldownSeconds());
        assertFalse(c.firstRunDm());

        PluginConfig bad = PluginConfig.from(new MapSource().with("pvp.toggle-cooldown-seconds", -3)
                .with("linked.role-id", "not-an-id"), warnings::add);
        assertEquals(30, bad.pvpToggleCooldownSeconds());
        assertEquals("", bad.linkedRoleId());
        assertEquals(2, warnings.size());
    }
}
