package com.mcserver.discordbot.api.event;

import org.bukkit.event.Event;

/** Every event here is called on the main thread, while the {@code api} module and {@code api.events} are on. */
public abstract class MinecordEvent extends Event {
}
