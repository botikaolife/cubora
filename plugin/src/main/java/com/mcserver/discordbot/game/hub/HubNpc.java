package com.mcserver.discordbot.game.hub;

import com.mcserver.discordbot.game.SavedLocation;

/**
 * A figure players click to go somewhere.
 *
 * @param look   the kind of mob, for example {@code villager}
 * @param pad    the alcove it stands in, counted from 0, or -1 for a place of its own
 * @param hidden staff removed a figure the hub had added by itself, so it must not come back
 */
public record HubNpc(String id, String look, HubAction action, String name, String about, SavedLocation place, int pad, boolean hidden) {

    HubNpc look(String now) { return new HubNpc(id, now, action, name, about, place, pad, hidden); }
    HubNpc action(HubAction now) { return new HubNpc(id, look, now, name, about, place, pad, hidden); }
    HubNpc name(String now) { return new HubNpc(id, look, action, now, about, place, pad, hidden); }
    HubNpc about(String now) { return new HubNpc(id, look, action, name, now, place, pad, hidden); }
    HubNpc place(SavedLocation now) { return new HubNpc(id, look, action, name, about, now, -1, false); }
    HubNpc hide() { return new HubNpc(id, look, action, name, about, place, -1, true); }
}
