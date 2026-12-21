package com.mcserver.discordbot.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BridgeChannelTest {

    @Test
    void storedSettingWinsOverConfig() {
        assertEquals("222222222222222222", ChatBridge.resolveChannelId("222222222222222222", "111111111111111111"));
    }

    @Test
    void fallsBackToConfigWhenNothingStored() {
        assertEquals("111111111111111111", ChatBridge.resolveChannelId(null, "111111111111111111"));
        assertEquals("111111111111111111", ChatBridge.resolveChannelId("  ", "111111111111111111"));
    }

    @Test
    void offDisablesEvenWhenConfigIsSet() {
        assertEquals("", ChatBridge.resolveChannelId("off", "111111111111111111"));
        assertEquals("", ChatBridge.resolveChannelId("OFF", "111111111111111111"));
    }

    @Test
    void nothingAnywhereMeansDisabled() {
        assertEquals("", ChatBridge.resolveChannelId(null, ""));
        assertEquals("", ChatBridge.resolveChannelId(null, null));
    }
}
