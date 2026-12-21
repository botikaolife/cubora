package com.mcserver.discordbot.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Reads the shipped sources (no Discord connection needed). A usage hint, a permission refusal or a failure must
 * not be posted with {@code event.getChannel().sendMessage}: on a slash command that shows it to the whole channel.
 * It goes through {@code event.replyPrivate}, which is the same channel message for a {@code !prefix} command and an
 * ephemeral reply for a slash command. Also checks that the interaction sites use {@link ReplyPolicy}.
 *
 * Runs with the plugin directory as the working directory (Maven does that); it also finds {@code plugin/}.
 */
class ReplySourceTest {

    /** Start of a message that is an error, refusal or usage hint. */
    static final List<String> ERROR_STARTS = List.of(
            "You don't have permission", "You need", "Please ", "Usage:", "This command", "I can't",
            "I don't have permission", "Couldn't", "That failed", "That action failed", "The server didn't answer",
            "The server refused", "A shutdown is already", "Minutes must", "Nicknames can't", "Discord timeouts",
            "Reminders can be", "Your Discord account isn't linked", "They can't", "You can't");

    private static final Pattern CHANNEL_SEND = Pattern.compile("getChannel\\(\\)\\s*\\.sendMessage\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    private static Path root() {
        for (String candidate : new String[] {"src/main/java", "plugin/src/main/java"}) {
            Path p = Path.of(candidate);
            if (Files.isDirectory(p)) return p.resolve("com/mcserver/discordbot");
        }
        throw new IllegalStateException("cannot find src/main/java from " + Path.of("").toAbsolutePath());
    }

    private static List<Path> commandSources() throws IOException {
        try (Stream<Path> s = Files.walk(root().resolve("commands"))) {
            return s.filter(f -> f.toString().endsWith(".java")).sorted().toList();
        }
    }

    @Test
    void errorsInCommandsAreNeverPostedToTheChannel() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : commandSources()) {
            Matcher m = CHANNEL_SEND.matcher(Files.readString(file));
            while (m.find()) {
                String text = m.group(1);
                if (ERROR_STARTS.stream().anyMatch(text::startsWith)) {
                    offenders.add(file.getFileName() + ": " + text);
                }
            }
        }
        assertTrue(offenders.isEmpty(), "use event.replyPrivate for: " + offenders);
    }

    @Test
    void thePatternReallyFindsASend() {
        Matcher m = CHANNEL_SEND.matcher("event.getChannel().sendMessage(\"Usage: `!x`\").queue();");
        assertTrue(m.find());
        assertEquals("Usage: `!x`", m.group(1));
        assertTrue(ERROR_STARTS.stream().anyMatch("Couldn't lock it"::startsWith));
        assertFalse(CHANNEL_SEND.matcher("event.replyPrivate(\"Usage: x\");").find());
    }

    @Test
    void interactionSitesAskThePolicyInsteadOfWritingTrueOrFalse() throws IOException {
        for (String file : List.of("listeners/SlashCommandListener.java", "setup/SetupCommand.java",
                "commands/ticket/TicketCommand.java", "admin/ConfirmManager.java", "commands/SlashContext.java")) {
            String source = Files.readString(root().resolve(file));
            assertTrue(source.contains("ReplyPolicy"), file + " should use ReplyPolicy");
            assertFalse(source.contains("setEphemeral(true)"), file + " has a hard-coded setEphemeral(true)");
            assertFalse(source.contains("deferReply(true)"), file + " has a hard-coded deferReply(true)");
        }
    }

    @Test
    void theWizardUsesItsOwnSurface() throws IOException {
        String setup = Files.readString(root().resolve("setup/SetupCommand.java"));
        assertTrue(setup.contains("Surface.SETUP_WIZARD"));
        assertTrue(setup.contains("Surface.BUTTON_REJECTION"));
    }
}
