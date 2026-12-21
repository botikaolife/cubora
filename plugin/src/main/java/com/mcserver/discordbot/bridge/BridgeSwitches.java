package com.mcserver.discordbot.bridge;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Whether an event is relayed right now: the bridge module is on and the event's setting is on. Pure. */
public final class BridgeSwitches {

    private final BooleanSupplier moduleOn;
    private final Predicate<String> setting;

    public BridgeSwitches(BooleanSupplier moduleOn, Predicate<String> setting) {
        this.moduleOn = moduleOn;
        this.setting = setting;
    }

    public boolean moduleOn() {
        return moduleOn.getAsBoolean();
    }

    public boolean relays(BridgeEvent event) {
        return moduleOn() && setting.test(event.key());
    }
}
