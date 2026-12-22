package com.mcserver.discordbot.cross;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mcserver.discordbot.game.custom.Rule;
import com.mcserver.discordbot.admin.Tier;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class AutomationOnDiscordTest {

    private static Rule rule(String step) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString("when: join\ndo: ['" + step + "']\n");
        return Rule.parse("r", y, n -> true);
    }

    @Test
    void onlyTheOwnerStartsRulesThatRunCommands() throws Exception {
        assertTrue(AutomationOnDiscord.mayStart(rule("message hi"), Tier.ADMIN));
        for (String s : new String[] {"command spawn", "console save-all"}) {
            assertFalse(AutomationOnDiscord.mayStart(rule(s), Tier.ADMIN), s);
            assertTrue(AutomationOnDiscord.mayStart(rule(s), Tier.OWNER), s);
        }
    }

    @Test
    void theSlashCommandHasItsSubcommands() {
        assertEquals(7, ((net.dv8tion.jda.api.interactions.commands.build.SlashCommandData) new AutomationOnDiscord(null, "!", n -> false).getSlashData()).getSubcommands().size());
    }
}
