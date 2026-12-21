package com.mcserver.discordbot.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mcserver.discordbot.bridge.BridgeEvent;
import org.junit.jupiter.api.Test;

class BridgeSettingsTest {

    @Test
    void everyEventIsABooleanOfTheBridgeModuleDefaultingToOn() {
        ModuleRegistry r = ModuleCatalog.defaults();
        assertEquals(ModuleSide.DISCORD, r.module(BridgeEvent.MODULE).side());
        for (BridgeEvent e : BridgeEvent.values()) {
            SettingDefinition def = r.setting(e.key());
            assertEquals(BridgeEvent.MODULE, def.moduleId());
            assertEquals(SettingType.BOOLEAN, def.type());
            assertEquals("true", def.defaultValue());
            assertEquals(e.legacyPath(), def.legacyPath());
        }
        assertEquals(BridgeEvent.values().length + 1, r.settingsOf(BridgeEvent.MODULE).size());
    }
}
