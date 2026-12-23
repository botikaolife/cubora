package com.mcserver.discordbot.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CommandOwnersTest {

    private CommandOwners owners;
    private final Map<String, ModuleManager.State> states = new HashMap<>();
    private final Function<String, ModuleManager.State> state =
            id -> states.getOrDefault(id, ModuleManager.State.DISABLED);

    @BeforeEach
    void setUp() {
        ModuleRegistry registry = new ModuleRegistry();
        registry.register(new ModuleDefinition("homes", "Homes", "Personal homes.", ModuleSide.MINECRAFT, true, null));
        registry.register(new ModuleDefinition("economy", "Economy", "Money.", ModuleSide.MINECRAFT, true, null));
        owners = new CommandOwners(registry, "Minecord");
        owners.own("home", "homes");
        owners.own("sethome", "homes");
        owners.own("balance", "economy");
        owners.own("bal", "economy"); // alias
        states.put("homes", ModuleManager.State.RUNNING);
        states.put("economy", ModuleManager.State.DISABLED);
    }

    @Test
    void ownerMatchesCaseSlashAndNamespace() {
        assertEquals("homes", owners.owner("home"));
        assertEquals("homes", owners.owner("HOME"));
        assertEquals("homes", owners.owner("/home"));
        assertEquals("homes", owners.owner("minecord:home"));
        assertEquals("economy", owners.owner("bal"));
        assertNull(owners.owner("settings"), "unowned commands are always available");
        assertNull(owners.owner("other:home"), "another plugin's namespaced command is not ours");
    }

    @Test
    void onlyRunningModulesCommandsAreAllowed() {
        assertTrue(owners.allowed("home", state));
        assertFalse(owners.allowed("balance", state));
        assertTrue(owners.allowed("settings", state));
        states.put("homes", ModuleManager.State.FAILED);
        assertFalse(owners.allowed("home", state), "a module that failed to start must not expose its commands");
    }

    @Test
    void hiddenListsDisabledCommandsIncludingAliasesAndNamespacedForms() {
        List<String> offered = List.of("home", "balance", "bal", "minecord:bal", "settings", "minecord:home");
        assertEquals(List.of("balance", "bal", "minecord:bal"), owners.hidden(offered, state));
    }

    @Test
    void refusalExplainsHowToTurnItBackOnOnlyToManagers() {
        assertNull(owners.refusal("home", ModuleManager.State.RUNNING, true));
        assertNull(owners.refusal("settings", ModuleManager.State.DISABLED, false));

        String player = owners.refusal("balance", ModuleManager.State.DISABLED, false);
        assertEquals("Economy is turned off on this server.", player);

        String admin = owners.refusal("bal", ModuleManager.State.DISABLED, true);
        assertTrue(admin.contains("/settings set economy.enabled on"), admin);
        assertTrue(admin.contains("data was kept"), admin);

        String failed = owners.refusal("home", ModuleManager.State.FAILED, false);
        assertTrue(failed.startsWith("Homes could not start"), failed);
    }

    @Test
    void aCommandCannotBelongToTwoModules() {
        assertThrows(IllegalStateException.class, () -> owners.own("home", "economy"));
        owners.own("home", "homes"); // re-recording the same owner is harmless
        assertThrows(IllegalStateException.class, () -> owners.own("x", "nope"));
    }

    @Test
    void commandsOfListsInRecordedOrder() {
        assertEquals(List.of("home", "sethome"), owners.commandsOf("homes"));
        assertEquals(List.of("balance", "bal"), owners.commandsOf("economy"));
    }
}
