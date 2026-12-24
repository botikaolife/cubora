package com.mcserver.discordbot.setup;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerQuestionsTest {

    @Test
    void shortMessagesAndQuestionsAboutTheAddressOrVersionAreAnswered() {
        for (String text : List.of("ip", "IP?", "mi az ip", "what's the server address?", "verzió?", "which version", "Mi az IP címe?")) {
            assertTrue(ServerQuestions.asks(text), text);
        }
        for (String text : List.of("zip it", "recipe?", "/ip", "I liked the old version of that map much more than this one", "hello")) {
            assertFalse(ServerQuestions.asks(text), text);
        }
    }

    @Test
    void anUnknownAddressIsSaidSo() {
        assertTrue(ServerQuestions.answer("", "1.20.4").contains("not set yet"));
        assertTrue(ServerQuestions.answer("play.example.com", null).contains("`play.example.com`"));
    }
}
