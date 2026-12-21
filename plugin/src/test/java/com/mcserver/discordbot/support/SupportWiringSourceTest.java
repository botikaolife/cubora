package com.mcserver.discordbot.support;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Reads the shipped sources (no Discord connection needed) to prove that the three support commands really go
 * through {@link SupportService} and {@link TicketRules}, and that the plugin builds one shared service.
 * Runs with the plugin directory as the working directory (Maven does that); it also finds {@code plugin/}.
 */
class SupportWiringSourceTest {

    private static String source(String file) throws IOException {
        for (String candidate : new String[] {"src/main/java", "plugin/src/main/java"}) {
            Path p = Path.of(candidate);
            if (Files.isDirectory(p)) return Files.readString(p.resolve("com/mcserver/discordbot").resolve(file));
        }
        throw new IllegalStateException("run from the plugin directory");
    }

    @Test
    void suggestionsGoThroughTheServiceAndPostTheCleanedText() throws IOException {
        String s = source("commands/utility/SuggestCommand.java");
        assertTrue(s.contains("SupportService support"));
        assertTrue(s.contains("support.suggest("));
        assertTrue(s.contains(".setDescription(verdict.text())"), "the embed shows the cleaned text");
        assertFalse(s.contains("setDescription(suggestion)"));
        assertTrue(s.contains("support.suggestionFailed("), "a failed post gives the turn back");
        assertTrue(s.contains("suggestionChannelId("), "the configured channel is used");
    }

    @Test
    void reportsGoThroughTheServiceAndPostTheCleanedReason() throws IOException {
        String s = source("commands/utility/ReportCommand.java");
        assertTrue(s.contains("support.report("));
        assertTrue(s.contains("String reason = verdict.text();"));
        assertFalse(s.contains("String reason = ArgsUtil"), "the raw reason is never posted");
        assertEquals(2, count(s, "support.reportFailed("), "both the channel failure and the fallback failure give the turn back");
    }

    @Test
    void ticketsUseTheOwnerMarkerTheUniqueNameAndTheLimits() throws IOException {
        // /ticket and the ticket panels share one desk, so the rules are checked there.
        String s = source("guild/tickets/TicketDesk.java");
        assertTrue(source("commands/ticket/TicketCommand.java").contains("desk.open("));
        assertTrue(source("commands/ticket/TicketCommand.java").contains("desk.close("));
        assertTrue(s.contains("support.ticketReason("));
        assertTrue(s.contains("support.refuseTicket("));
        assertTrue(s.contains("TicketRules.channelName("));
        assertTrue(s.contains("TicketRules.ownerOf("), "owners are read from the topic");
        assertTrue(s.contains("TicketRules.topicFor("));
        assertTrue(s.contains("TicketRules.canClose("));
        assertFalse(s.contains("getTextChannelsByName"), "an open ticket is judged by owner, never by channel name");
        assertFalse(s.contains("\"ticket-\" +"), "the channel name comes from TicketRules");
        assertFalse(s.contains("Manage Channels` permission."), "the old misleading failure text is gone");
        assertFalse(s.contains("TOPIC_PREFIX"), "the topic format lives in TicketRules only");
    }

    @Test
    void theOpenCheckRunsBeforeTheChannelIsCreated() throws IOException {
        String s = source("guild/tickets/TicketDesk.java");
        int refuse = s.indexOf("support.refuseTicket(");
        int create = s.indexOf("guild.createTextChannel(");
        assertTrue(refuse > 0 && create > refuse, "refuse first, create after");
        assertTrue(s.indexOf("support.ticketReason(") < create, "a too long reason is refused before any channel exists");
    }

    @Test
    void thePluginBuildsOneSharedServiceForAllThree() throws IOException {
        String s = source("DiscordBotPlugin.java");
        assertEquals(1, count(s, "new SupportService("));
        assertTrue(s.contains("new SuggestCommand(support, communityWiring.suggestions())"));
        assertTrue(s.contains("new ReportCommand(reportChannel, support)"));
        assertTrue(s.contains("communityWiring.ticketDesk(support, ticketCategory)"));
        assertTrue(s.contains("new TicketCommand(ticketDesk)"));
    }

    @Test
    void rulesAreVisibleToEveryoneButEveryChangeNeedsManageServer() throws IOException {
        String s = source("commands/utility/RulesCommand.java");
        int gate = s.indexOf("ManageServerCheck.allowed(event)");
        assertTrue(gate > 0);
        assertTrue(s.contains("case \"add\", \"edit\", \"remove\", \"set\", \"post\" -> {"), "all five staff actions share one gate");
        assertTrue(gate > s.indexOf("case \"add\", \"edit\""), "the gate sits inside that branch");
        assertTrue(s.indexOf("case \"view\" ->") < s.indexOf("case \"add\", \"edit\""), "view is not gated");
        assertTrue(s.contains("rules.add(") && s.contains("rules.edit(") && s.contains("rules.remove(") && s.contains("rules.set("));
        assertFalse(s.contains("RulesDoc."), "every rule check lives in RulesService");
    }

    @Test
    void theSupportSettingsCommandIsGatedAndAnswersPrivately() throws IOException {
        String s = source("commands/utility/SupportCommand.java");
        assertTrue(s.contains("ManageServerCheck.allowed(event)"));
        assertTrue(s.contains("event.replyPrivate(result.message())"));
        assertFalse(s.contains("sendMessage"), "nothing from the settings command is posted to the channel");
    }

    @Test
    void bothNewCommandsAreRegisteredAndHaveASlashSpecWithShortDescriptions() throws IOException {
        String plugin = source("DiscordBotPlugin.java");
        assertTrue(plugin.contains("new RulesCommand(new RulesService(supportAccess))"));
        assertTrue(plugin.contains("new SupportCommand(new SupportAdmin(supportAccess, supportSettings))"));
        String specs = source("commands/SlashSpecs.java");
        assertTrue(specs.contains("put(\"rules\","));
        assertTrue(specs.contains("put(\"support\","));
        for (String file : new String[] {"commands/utility/RulesCommand.java", "commands/utility/SupportCommand.java"}) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("getDescription\\(\\) \\{ return \"([^\"]*)\"").matcher(source(file));
            assertTrue(m.find(), file);
            assertTrue(m.group(1).length() <= 100 && !m.group(1).isBlank(), file + " description: " + m.group(1));
        }
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) n++;
        return n;
    }
}
