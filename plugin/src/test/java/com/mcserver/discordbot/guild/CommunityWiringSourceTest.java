package com.mcserver.discordbot.guild;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reads the JDA-bound community sources, which can't be driven without a Discord connection. */
class CommunityWiringSourceTest {

    private static final Path ROOT = Path.of("src/main/java/com/mcserver/discordbot");

    private static String source(String file) throws IOException {
        return Files.readString(ROOT.resolve(file));
    }

    private static List<Path> communitySources() throws IOException {
        try (Stream<Path> s = Files.walk(ROOT.resolve("guild"))) {
            return s.filter(f -> f.toString().endsWith(".java")).sorted().toList();
        }
    }

    @Test
    void everyCommunityCommandChecksWhoIsAskingWhenItRuns() throws IOException {
        for (Path file : communitySources()) {
            String s = Files.readString(file);
            if (!s.contains("public void executeSlash(")) continue;
            if (file.getFileName().toString().equals("ProfileCommand.java")) continue; // only touches the invoker's own profile
            assertTrue(s.contains("Staff.is"), file.getFileName() + " must check staff or Manage Server");
        }
    }

    @Test
    void everyListenerAsksWhetherItsModuleIsOnInThatServer() throws IOException {
        for (Path file : communitySources()) {
            String s = Files.readString(file);
            if (!s.contains("extends ListenerAdapter") || file.getFileName().toString().equals("Interactions.java")) continue;
            assertTrue(s.contains("modules.isOn(") || s.contains("target("), file.getFileName() + " must check its module per server");
        }
        String logs = source("guild/logs/LogsCommand.java");
        assertTrue(logs.contains("modules.isOn(guild.getId(), MODULE)"));
    }

    @Test
    void buttonsRecheckStateAndPermissionsWhenPressed() throws IOException {
        String desk = source("guild/tickets/TicketDesk.java");
        assertTrue(desk.indexOf("Staff.isStaff(event.getMember(), config)") < desk.indexOf("store.claim("), "claim checks staff first");
        String menus = source("guild/roles/RoleMenuCommand.java");
        assertTrue(menus.indexOf("RoleSafety.problem(role)", menus.indexOf("public void button(")) > 0, "role safety is checked per press");
        String apps = source("guild/apps/ApplicationCommand.java");
        assertTrue(apps.indexOf("Staff.isStaff(member, config)", apps.indexOf("public void button(")) > 0);
        String verify = source("guild/verify/VerifyCommand.java");
        assertTrue(verify.indexOf("RoleSafety.problem(role)", verify.indexOf("public void modal(")) > 0, "the role is checked again after the question");
    }

    @Test
    void theRouterNeverLeavesAnInteractionUnanswered() throws IOException {
        String s = source("guild/Interactions.java");
        assertTrue(s.contains("catch (RuntimeException e)"));
        assertTrue(s.contains("event.isAcknowledged()"));
        assertTrue(s.contains("modules.isOn(guildId, entry.moduleId())"));
    }

    @Test
    void thePluginWiresTheCommunityModules() throws IOException {
        String s = source("DiscordBotPlugin.java");
        assertTrue(s.contains("communityWiring.start()"));
        assertTrue(s.contains("communityWiring.listeners()"));
        assertTrue(s.contains("slashRegistration.setFilter(guildModules::commandAllowed)"));
        assertTrue(s.contains("new SlashCommandListener(commands, guildModules::commandAllowed)"));
        assertTrue(s.contains("communityWiring.shutdown()"));
        assertTrue(s.contains("GatewayIntent.GUILD_VOICE_STATES") && s.contains("GatewayIntent.GUILD_MESSAGE_REACTIONS"));
        String wiring = source("guild/CommunityWiring.java");
        for (CommunityModules.Def d : CommunityModules.ALL) {
            assertTrue(wiring.contains("bind(\"" + d.id() + "\"") || wiring.contains(".MODULE"), d.id() + " is bound");
        }
        assertFalse(wiring.contains("setEphemeral(false)"));
    }

    @Test
    void publicPostsNeverPingEveryone() throws IOException {
        for (Path file : communitySources()) {
            String s = Files.readString(file);
            assertFalse(s.contains("MentionType.EVERYONE"), file.getFileName() + " may not allow @everyone pings");
        }
    }
}
