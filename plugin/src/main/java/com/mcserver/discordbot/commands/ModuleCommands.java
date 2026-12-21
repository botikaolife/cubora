package com.mcserver.discordbot.commands;

import com.mcserver.discordbot.settings.ModuleLifecycle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Ties Discord commands to a module. While the module is on, its commands are in the live command map (so the
 * prefix handler, {@code /help} and slash registration see them); when it is switched off they are removed, and
 * {@code changed} runs so the slash commands on Discord are brought in line. Nothing here touches stored data.
 *
 * <p>The live map is shared with the listeners and must be a synchronized map. Read it with {@link #snapshot}.
 */
public final class ModuleCommands {

    private final Map<String, BotCommand> live;
    private final Predicate<String> allowed;
    private final Runnable changed;
    private final Map<String, List<BotCommand>> owned = new LinkedHashMap<>();

    /**
     * @param live    the shared command map the listeners read
     * @param allowed false for a command name listed in {@code disabled-commands} (never registered, even when its module is on)
     * @param changed called after commands were added or removed, e.g. to re-register slash commands
     */
    public ModuleCommands(Map<String, BotCommand> live, Predicate<String> allowed, Runnable changed) {
        this.live = live;
        this.allowed = allowed;
        this.changed = changed;
    }

    /** Declares which commands belong to a module. Nothing is registered until the module's lifecycle is enabled. */
    public synchronized ModuleCommands own(String moduleId, BotCommand... commands) {
        if (owned.containsKey(moduleId)) throw new IllegalStateException("Commands already declared for module " + moduleId);
        owned.put(moduleId, List.of(commands));
        return this;
    }

    /** The start/stop behaviour for the module: add its commands on enable, remove them on disable. */
    public synchronized ModuleLifecycle lifecycle(String moduleId) {
        List<BotCommand> commands = owned.get(moduleId);
        if (commands == null) throw new IllegalStateException("No commands declared for module " + moduleId);
        return new ModuleLifecycle() {
            @Override
            public void enable() {
                for (BotCommand command : commands) {
                    if (allowed.test(command.getName())) live.put(command.getName(), command);
                }
                changed.run();
            }

            @Override
            public void disable() {
                for (BotCommand command : commands) {
                    // Only remove our own entry, never a different command that took the name.
                    live.remove(command.getName(), command);
                }
                changed.run();
            }
        };
    }

    /** A copy of the live commands in registration order, safe to iterate while modules are switched. */
    public static List<BotCommand> snapshot(Map<String, BotCommand> live) {
        synchronized (live) {
            return new ArrayList<>(live.values());
        }
    }
}
