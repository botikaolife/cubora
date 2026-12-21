package com.mcserver.discordbot.settings;

/**
 * What a module does when it is switched on or off. {@link #enable()} registers listeners, commands and tasks;
 * {@link #disable()} unregisters them. Neither may delete stored data: switching a module off and on again
 * must bring everything back.
 */
public interface ModuleLifecycle {
    void enable() throws Exception;

    void disable() throws Exception;
}
