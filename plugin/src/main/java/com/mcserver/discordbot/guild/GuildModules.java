package com.mcserver.discordbot.guild;

import com.mcserver.discordbot.support.SettingsAccess;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Per-server module switches for the Discord modules. A module works in a server only when it is running for the
 * whole plugin (the owner's {@code /settings} switch) and the server has not switched it off with {@code /modules}.
 * The per-server choice is stored in the settings table as {@code module.<id>} = {@code off}; no row means on, so
 * a new server gets everything the owner left on. Switching off never touches the module's data.
 *
 * <p>The command map tells slash registration which commands to leave out in a server that switched their module off.
 */
public final class GuildModules {

    public static final String KEY_PREFIX = "module.";

    private final Predicate<String> running;
    private final SettingsAccess settings;
    private final Map<String, String> commandModule = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String, String> names = Collections.synchronizedMap(new LinkedHashMap<>());

    /**
     * @param running  true while a module is running plugin-wide
     * @param settings the per-server settings table
     */
    public GuildModules(Predicate<String> running, SettingsAccess settings) {
        this.running = running;
        this.settings = settings;
    }

    /** Declares a Discord module that servers may switch, with its display name. */
    public GuildModules module(String moduleId, String displayName, String... commands) {
        names.put(moduleId, displayName);
        for (String command : commands) commandModule.put(command, moduleId);
        return this;
    }

    /** The switchable modules in declaration order. */
    public List<String> modules() {
        synchronized (names) {
            return List.copyOf(names.keySet());
        }
    }

    public String displayName(String moduleId) {
        return names.getOrDefault(moduleId, moduleId);
    }

    public boolean knows(String moduleId) {
        return names.containsKey(moduleId);
    }

    /** The module that owns a slash command, or null for a core command. */
    public String moduleOf(String command) {
        return commandModule.get(command);
    }

    public boolean runningGlobally(String moduleId) {
        return running.test(moduleId);
    }

    /** True when the server has not switched the module off (the plugin-wide switch is not considered). */
    public boolean allowedIn(String guildId, String moduleId) {
        if (guildId == null) return true;
        String stored = settings.get(guildId, KEY_PREFIX + moduleId);
        return stored == null || !stored.equalsIgnoreCase("off");
    }

    /** The one question every Discord handler asks: does this module work in this server right now? */
    public boolean isOn(String guildId, String moduleId) {
        return running.test(moduleId) && allowedIn(guildId, moduleId);
    }

    /** False when the command belongs to a module that is off in this server. Core commands are always allowed. */
    public boolean commandAllowed(String guildId, String command) {
        String module = commandModule.get(command);
        return module == null || isOn(guildId, module);
    }

    public void setAllowed(String guildId, String moduleId, boolean on) {
        if (on) settings.remove(guildId, KEY_PREFIX + moduleId);
        else settings.set(guildId, KEY_PREFIX + moduleId, "off");
    }

    /** One line for {@code /modules list}. */
    public String describe(String guildId, String moduleId) {
        if (!running.test(moduleId)) return "off for the whole plugin (owner: /settings)";
        return allowedIn(guildId, moduleId) ? "on" : "off in this server";
    }
}
