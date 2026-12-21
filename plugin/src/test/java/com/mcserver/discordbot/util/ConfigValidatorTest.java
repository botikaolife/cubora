package com.mcserver.discordbot.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ConfigValidatorTest {

    @Test
    void blankIsValid() {
        assertTrue(ConfigValidator.isValidOptionalId(""));
        assertTrue(ConfigValidator.isValidOptionalId("   "));
        assertTrue(ConfigValidator.isValidOptionalId(null));
    }

    @Test
    void acceptsSnowflakes() {
        assertTrue(ConfigValidator.isValidOptionalId("123456789012345678"));
        assertEquals("123456789012345678", ConfigValidator.cleanId(" 123456789012345678 "));
    }

    @Test
    void rejectsGarbage() {
        assertFalse(ConfigValidator.isValidOptionalId("general"));
        assertFalse(ConfigValidator.isValidOptionalId("123"));
        assertEquals("", ConfigValidator.cleanId("#general"));
    }

    @Test
    void prefixRules() {
        assertTrue(ConfigValidator.isValidPrefix("!"));
        assertTrue(ConfigValidator.isValidPrefix("mc!"));
        assertFalse(ConfigValidator.isValidPrefix(""));
        assertFalse(ConfigValidator.isValidPrefix("   "));
        assertFalse(ConfigValidator.isValidPrefix("a b"));
        assertFalse(ConfigValidator.isValidPrefix("toolong"));
        assertFalse(ConfigValidator.isValidPrefix(null));
    }
}
