package com.mcserver.discordbot.guild;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Discord shows at most 25 suggestions, and the plugin has more modules than that. */
class ModulesOptionTest {

    @Test
    void suggestsAtMostTwentyFiveAndUnderstandsIdsAndNames() {
        GuildModules modules = new GuildModules(id -> true, new GuildSettingsTest.Memory());
        for (int i = 10; i < 40; i++) modules.module("module" + i, "Feature " + i, "command" + i);
        ModulesCommand command = new ModulesCommand(modules, null, null, null);
        assertEquals(25, command.matching("").size());
        assertEquals(List.of("module39"), command.matching(" FEATURE 39"));
        assertEquals("module39", command.resolve("Feature 39"));
        assertEquals("module39", command.resolve("MODULE39 "));
        assertNull(command.resolve("module"));
        assertNull(command.resolve(null));
    }
}
