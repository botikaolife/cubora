package com.mcserver.discordbot.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SlashSpecsTest {

    /** Commands that describe their own slash form via SlashCapable and so have no spec. */
    private static final Set<String> NATIVE = SlashText.NATIVE_COMMANDS;

    @Test
    void everyPrefixCommandIsCoveredExactlyOnce() {
        assertEquals(63, SlashSpecs.names().size());
        Set<String> overlap = new HashSet<>(SlashSpecs.names());
        overlap.retainAll(NATIVE);
        assertTrue(overlap.isEmpty(), "native commands must not also have a spec: " + overlap);
        assertEquals(95, SlashSpecs.names().size() + NATIVE.size());
        assertTrue(SlashSpecs.names().size() + NATIVE.size() <= 100, "Discord allows 100 commands per server");
        assertEquals(95, SlashSpecs.totalCommands());
    }

    @Test
    void namesAreValidForDiscord() {
        for (String command : SlashSpecs.names()) {
            assertTrue(SlashSpecs.isValidName(command), "command name: " + command);
            for (SlashSpecs.Opt opt : SlashSpecs.get(command).options()) {
                assertTrue(SlashSpecs.isValidName(opt.name()), command + " option: " + opt.name());
                assertFalse(opt.description().isBlank(), command + "." + opt.name() + " needs a description");
                assertTrue(opt.description().length() <= 100, command + "." + opt.name() + " description too long");
            }
        }
    }

    @Test
    void discordLimitsAndOrderingRulesHold() {
        for (String command : SlashSpecs.names()) {
            var options = SlashSpecs.get(command).options();
            assertTrue(options.size() <= 25, command + " has too many options");
            boolean seenOptional = false;
            Set<String> names = new HashSet<>();
            for (SlashSpecs.Opt opt : options) {
                assertTrue(names.add(opt.name()), command + " repeats option " + opt.name());
                if (!opt.required()) seenOptional = true;
                else assertFalse(seenOptional, command + ": required option " + opt.name() + " follows an optional one");
                assertTrue(opt.choices().size() <= 25, command + "." + opt.name() + " has too many choices");
            }
        }
    }

    @Test
    void integerOptionsHaveSaneRanges() {
        for (String command : SlashSpecs.names()) {
            for (SlashSpecs.Opt opt : SlashSpecs.get(command).options()) {
                if (opt.type() == net.dv8tion.jda.api.interactions.commands.OptionType.INTEGER) {
                    assertNotNull(opt.min(), command + "." + opt.name());
                    assertNotNull(opt.max(), command + "." + opt.name());
                    assertTrue(opt.min() <= opt.max());
                }
            }
        }
    }

    @Test
    void validNamePattern() {
        assertTrue(SlashSpecs.isValidName("8ball"));
        assertTrue(SlashSpecs.isValidName("user_id"));
        assertFalse(SlashSpecs.isValidName("Ban"));
        assertFalse(SlashSpecs.isValidName("with space"));
        assertFalse(SlashSpecs.isValidName(""));
        assertFalse(SlashSpecs.isValidName(null));
    }

    @Test
    void aLongDescriptionIsCutLoudlyWhenBuildingTheCommand() {
        java.util.List<String> warnings = new java.util.ArrayList<>();
        BotCommand command = new BotCommand() {
            @Override public String getName() { return "kick"; }
            @Override public String getDescription() { return "d".repeat(150); }
            @Override public String getUsage() { return "!kick"; }
            @Override public String getCategory() { return "Moderation"; }
            @Override public void execute(CommandContext event, String[] args) { }
        };
        var data = SlashSpecs.toCommandData(command, SlashSpecs.get("kick"), warnings::add);
        assertEquals(100, data.getDescription().length());
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).startsWith("/kick:"), warnings.get(0));
    }

    @Test
    void aDescriptionThatFitsBuildsWithNoWarning() {
        java.util.List<String> warnings = new java.util.ArrayList<>();
        BotCommand command = new BotCommand() {
            @Override public String getName() { return "kick"; }
            @Override public String getDescription() { return "Kick a member"; }
            @Override public String getUsage() { return "!kick"; }
            @Override public String getCategory() { return "Moderation"; }
            @Override public void execute(CommandContext event, String[] args) { }
        };
        var data = SlashSpecs.toCommandData(command, SlashSpecs.get("kick"), warnings::add);
        assertEquals("Kick a member", data.getDescription());
        assertTrue(warnings.isEmpty());
    }
}
