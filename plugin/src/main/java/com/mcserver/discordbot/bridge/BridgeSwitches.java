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

    /** Whether chat lines say which world they came from. */
    public boolean worldTag() {
        return setting.test("bridge.world-tag");
    }

    public boolean relays(BridgeEvent event) {
        return moduleOn() && setting.test(event.key());
    }

    /** Sent without a sound or a pop-up. Only the server notices and joins and leaves can be. */
    public boolean silent(BridgeEvent event) {
        return (event == BridgeEvent.SERVER || event == BridgeEvent.JOIN_QUIT) && setting.test(event.key() + "-silent");
    }
}
