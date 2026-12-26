package com.mcserver.discordbot.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.db.Database;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ModuleCatalogTest {

    @Test
    void knowsEveryExistingGameplaySwitchAndTheDiscordModules() {
        ModuleRegistry r = ModuleCatalog.defaults();
        Set<String> ids = r.modules().stream().map(ModuleDefinition::id).collect(Collectors.toSet());
        assertEquals(Set.of("homes", "warps", "spawn", "tpa", "rtp", "economy", "trade", "kits", "stats", "moderation", "activity", "announcements", "protection",
                "adminutils", "social", "mail", "chat", "chatfilter", "visuals", "staff", "reports", "appeals", "claims", "blocklog",
                "rewards", "banknotes", "shop", "bounties", "bank", "auction", "jobs", "quests", "achievements", "seasons", "crates", "backpacks", "workstations", "panel", "combatlog",
                "worldrules", "hearts", "hardcore", "plots", "islands", "mines", "factions", "roleplay", "friends", "parties", "clans", "groups", "chestshops", "worlds", "hub", "twists", "manhunt", "oneblock", "sheep", "troll", "sounds", "login", "skins", "oldcombat", "mainrules", "unlocks", "arenas", "gameevents", "bundles", "menus", "automation", "customcommands", "health", "backups", "security", "joinguard", "privacy",
                "vault", "placeholders", "luckperms", "bedrock", "worldedit", "regions", "api", "language", "datamove",
                "leveling", "automod", "bridge",
                "verify", "rolemenus", "profiles", "cases", "antiraid", "logs", "tickets", "giveaways", "suggestions",
                "starboard", "events", "applications", "voice", "statusboard",
                "accounts", "playercards", "ranksync", "modsync", "mcappeals", "eventsync", "notifications", "mcfeeds", "discordmoney", "discordsettings", "remote", "clansync", "eventcast", "autocast", "opscast", "mydata", "settingvotes"), ids);
        // Modules that change what every player sees or protect land ship switched off; the owner opts in.
        Set<String> offByDefault = Set.of("chat", "chatfilter", "visuals", "claims", "blocklog",
                "rewards", "banknotes", "shop", "bounties", "bank", "auction", "jobs", "quests", "achievements", "seasons", "crates", "backpacks", "workstations", "panel", "combatlog",
                "worldrules", "hearts", "hardcore", "plots", "islands", "mines", "factions", "roleplay", "friends", "parties", "clans", "groups", "chestshops", "worlds", "hub", "twists", "manhunt", "oneblock", "sheep", "troll", "sounds", "login", "oldcombat", "unlocks", "arenas", "gameevents", "bundles", "menus", "automation", "customcommands", "health", "backups", "security", "joinguard", "privacy", "vault", "placeholders", "luckperms", "bedrock", "worldedit", "regions", "language", "datamove");
        for (ModuleDefinition m : r.modules()) {
            assertTrue(m.description().length() <= 100, m.id());
            assertEquals(m.enabledKey(), r.settingsOf(m.id()).get(0).key(), m.id() + ": the switch comes first");
            assertEquals(!offByDefault.contains(m.id()), m.defaultEnabled(), m.id() + " matches the shipped default");
        }
        assertEquals(List.of("moderation"), r.requirements("appeals"));
        assertEquals(List.of("appeals"), r.dependents("moderation"));
        assertEquals(List.of("economy"), r.suggestions("trade"));
        for (String id : List.of("rewards", "banknotes", "shop", "bounties", "bank", "auction", "jobs", "quests", "achievements", "seasons", "crates")) assertEquals(List.of("economy"), r.requirements(id), id);
        assertEquals(ModuleSide.DISCORD, r.module("leveling").side());
        assertEquals(ModuleSide.DISCORD, r.module("automod").side());
        assertEquals(ModuleSide.MINECRAFT, r.module("homes").side());
        assertEquals(List.of("leveling.enabled", "leveling.xp-per-message", "leveling.cooldown-seconds"),
                r.settingsOf("leveling").stream().map(SettingDefinition::key).toList());
    }

    @Test
    void levelingValuesFollowConfigThenStoredOverrideAndAreValidated() {
        SettingsServiceTest.MapConfig config = new SettingsServiceTest.MapConfig();
        try (Database db = Database.openInMemory()) {
            SettingsService s = new SettingsService(ModuleCatalog.defaults(), new ModuleSettingsStore(db), config, m -> { }, () -> 1L);
            s.load();
            assertEquals(15L, s.getInt("leveling.xp-per-message"));
            assertEquals(60L, s.getInt("leveling.cooldown-seconds"));

            config.values.put("leveling.xp-per-message", "25");
            assertEquals(25L, s.getInt("leveling.xp-per-message"));

            s.set("leveling.xp-per-message", "30", "test");
            assertEquals(30L, s.getInt("leveling.xp-per-message"));
            s.set("leveling.cooldown-seconds", "0", "test");
            assertEquals(0L, s.getInt("leveling.cooldown-seconds"));

            assertThrows(SettingException.class, () -> s.set("leveling.xp-per-message", "0", "test"));
            assertThrows(SettingException.class, () -> s.set("leveling.cooldown-seconds", "-1", "test"));
            assertEquals(30L, s.getInt("leveling.xp-per-message"));
        }
    }

    @Test
    void automodIsOnByDefaultAndHasNoLegacySwitch() {
        try (Database db = Database.openInMemory()) {
            SettingsService s = new SettingsService(ModuleCatalog.defaults(), new ModuleSettingsStore(db),
                    new SettingsServiceTest.MapConfig(), m -> { }, () -> 1L);
            s.load();
            assertTrue(s.isModuleEnabled("automod"));
            s.set("automod.enabled", "off", "test");
            assertFalse(s.isModuleEnabled("automod"));
        }
    }

    @Test
    void legacyConfigPathsAreHonoured() {
        SettingsServiceTest.MapConfig config = new SettingsServiceTest.MapConfig();
        config.values.put("gameplay.economy.enabled", "false");
        config.values.put("features.leveling", "false");
        try (Database db = Database.openInMemory()) {
            SettingsService s = new SettingsService(ModuleCatalog.defaults(), new ModuleSettingsStore(db), config, m -> { }, () -> 1L);
            s.load();
            assertFalse(s.isModuleEnabled("economy"));
            assertFalse(s.isModuleEnabled("leveling"));
            assertTrue(s.isModuleEnabled("homes"));
        }
    }

    @Test
    void pairsThatSeveralWorldsKeepApartOnlyClashWithoutThem() {
        ModuleRegistry registry = ModuleCatalog.defaults();
        assertTrue(registry.clash("hearts", "hardcore", false));
        assertFalse(registry.clash("hardcore", "hearts", true));
        assertTrue(registry.clash("claims", "factions", false));
        assertFalse(registry.clash("factions", "claims", true));
    }
}
