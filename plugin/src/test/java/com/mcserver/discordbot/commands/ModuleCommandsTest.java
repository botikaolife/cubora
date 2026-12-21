package com.mcserver.discordbot.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.config.ConfigSource;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.settings.ModuleCatalog;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.ModuleRegistry;
import com.mcserver.discordbot.settings.ModuleSettingsStore;
import com.mcserver.discordbot.settings.SettingsService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ModuleCommandsTest {

    private static BotCommand command(String name) {
        return new BotCommand() {
            @Override public String getName() { return name; }
            @Override public String getDescription() { return "test"; }
            @Override public String getUsage() { return "!" + name; }
            @Override public String getCategory() { return "Test"; }
            @Override public void execute(CommandContext event, String[] args) { }
        };
    }

    private final Map<String, BotCommand> live = Collections.synchronizedMap(new LinkedHashMap<>());
    private int changes;

    private ModuleCommands moduleCommands(java.util.function.Predicate<String> allowed) {
        return new ModuleCommands(live, allowed, () -> changes++);
    }

    @Test
    void nothingIsRegisteredUntilTheModuleIsEnabled() {
        ModuleCommands mc = moduleCommands(n -> true).own("leveling", command("rank"), command("leaderboard"));
        mc.lifecycle("leveling");
        assertTrue(live.isEmpty());
        assertEquals(0, changes);
    }

    @Test
    void enableAddsAndDisableRemovesAndBothReportAChange() throws Exception {
        ModuleCommands mc = moduleCommands(n -> true).own("leveling", command("rank"), command("leaderboard"));
        var lifecycle = mc.lifecycle("leveling");

        lifecycle.enable();
        assertEquals(List.of("rank", "leaderboard"), new ArrayList<>(live.keySet()));
        assertEquals(1, changes);

        lifecycle.disable();
        assertTrue(live.isEmpty());
        assertEquals(2, changes);

        lifecycle.enable(); // switching back on brings them back
        assertEquals(2, live.size());
        assertEquals(3, changes);
    }

    @Test
    void aCommandListedAsDisabledIsNeverRegisteredEvenWhenTheModuleIsOn() throws Exception {
        ModuleCommands mc = moduleCommands(n -> !n.equals("leaderboard")).own("leveling", command("rank"), command("leaderboard"));
        mc.lifecycle("leveling").enable();
        assertEquals(List.of("rank"), new ArrayList<>(live.keySet()));
    }

    @Test
    void disableOnlyRemovesItsOwnEntry() throws Exception {
        BotCommand mine = command("rank");
        BotCommand other = command("rank");
        ModuleCommands mc = moduleCommands(n -> true).own("leveling", mine);
        var lifecycle = mc.lifecycle("leveling");
        lifecycle.enable();
        live.put("rank", other); // something else took the name
        lifecycle.disable();
        assertSame(other, live.get("rank"));
    }

    @Test
    void modulesAreIndependent() throws Exception {
        ModuleCommands mc = moduleCommands(n -> true)
                .own("leveling", command("rank"))
                .own("automod", command("automod"));
        mc.lifecycle("leveling").enable();
        mc.lifecycle("automod").enable();
        mc.lifecycle("leveling").disable();
        assertEquals(List.of("automod"), new ArrayList<>(live.keySet()));
    }

    @Test
    void declaringTwiceOrUsingAnUndeclaredModuleFailsLoudly() {
        ModuleCommands mc = moduleCommands(n -> true).own("leveling", command("rank"));
        assertThrows(IllegalStateException.class, () -> mc.own("leveling", command("x")));
        assertThrows(IllegalStateException.class, () -> mc.lifecycle("nope"));
    }

    @Test
    void snapshotIsACopyInRegistrationOrder() {
        live.put("b", command("b"));
        live.put("a", command("a"));
        List<BotCommand> copy = ModuleCommands.snapshot(live);
        live.clear();
        assertEquals(List.of("b", "a"), copy.stream().map(BotCommand::getName).toList());
    }

    /** The real wiring: the module manager flips the switch, the commands follow, data is not involved. */
    @Test
    void switchingTheModuleThroughTheManagerAddsAndRemovesItsCommands() {
        ConfigSource empty = new ConfigSource() {
            @Override public String getString(String path, String def) { return def; }
            @Override public boolean getBoolean(String path, boolean def) { return def; }
            @Override public long getLong(String path, long def) { return def; }
            @Override public List<String> getStringList(String path) { return List.of(); }
        };
        try (Database db = Database.openInMemory()) {
            ModuleRegistry registry = ModuleCatalog.defaults();
            SettingsService settings = new SettingsService(registry, new ModuleSettingsStore(db), empty, m -> { }, () -> 1L);
            settings.load();
            ModuleManager manager = new ModuleManager(registry, settings, m -> { });
            ModuleCommands mc = moduleCommands(n -> true).own("leveling", command("rank"), command("leaderboard"));
            manager.bind("leveling", mc.lifecycle("leveling"));

            manager.start(com.mcserver.discordbot.settings.ModuleSide.DISCORD);
            assertEquals(2, live.size());

            assertTrue(manager.setEnabled("leveling", false, "test").ok());
            assertTrue(live.isEmpty());
            assertFalse(manager.isRunning("leveling"));

            // A fresh start with the stored "off" keeps the commands out.
            ModuleManager restarted = new ModuleManager(registry, settings, m -> { });
            restarted.bind("leveling", mc.lifecycle("leveling"));
            restarted.start(com.mcserver.discordbot.settings.ModuleSide.DISCORD);
            assertTrue(live.isEmpty());

            assertTrue(restarted.setEnabled("leveling", true, "test").ok());
            assertEquals(2, live.size());
        }
    }
}
