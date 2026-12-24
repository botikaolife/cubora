package com.mcserver.discordbot.settings;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Which module owns which command, and what a command does while its module is not running.
 *
 * <p>This is the single place that decides whether a module's command is usable: a command answers only while its
 * module is {@link ModuleManager.State#RUNNING}, and is hidden from players' command lists (tab completion) otherwise.
 * Commands with no owner (settings, setup, help, /cubora, /back, /ranks) are always available. No Bukkit types are
 * used here so the rules can be unit-tested; {@code game.CommandGate} applies them to real commands.
 */
public final class CommandOwners {

    private final ModuleRegistry registry;
    private final String namespace;
    private final Map<String, String> owners = new LinkedHashMap<>();

    /** @param namespace the plugin's command prefix without the colon (e.g. {@code cubora} for {@code /cubora:home}) */
    public CommandOwners(ModuleRegistry registry, String namespace) {
        this.registry = registry;
        this.namespace = namespace.toLowerCase(Locale.ROOT);
    }

    /**
     * Records that {@code label} (a command name or alias) belongs to {@code moduleId}.
     *
     * @throws IllegalStateException unknown module, or the label already belongs to another module
     */
    public synchronized void own(String label, String moduleId) {
        if (registry.module(moduleId) == null) throw new IllegalStateException("Module not registered: " + moduleId);
        String key = normalise(label);
        String previous = owners.putIfAbsent(key, moduleId);
        if (previous != null && !previous.equals(moduleId)) {
            throw new IllegalStateException("/" + key + " already belongs to " + previous + ", not " + moduleId);
        }
    }

    /** The owning module ID, or null for an always-available command. Accepts {@code cubora:home}, {@code HOME} etc. */
    public synchronized String owner(String label) {
        return owners.get(normalise(label));
    }

    /** True when the command may run now. */
    public synchronized boolean allowed(String label, Function<String, ModuleManager.State> state) {
        String module = owner(label);
        return module == null || state.apply(module) == ModuleManager.State.RUNNING;
    }

    /**
     * The labels in {@code offered} that a player should not see because their module is not running. Namespaced
     * forms ({@code cubora:home}) are matched too. The input is not modified.
     */
    public synchronized List<String> hidden(Collection<String> offered, Function<String, ModuleManager.State> state) {
        List<String> out = new ArrayList<>();
        for (String label : offered) {
            if (!allowed(label, state)) out.add(label);
        }
        return out;
    }

    /**
     * What to tell someone who used a command whose module is not running, or null if it may run.
     *
     * @param canManage true when the sender may change settings; they also get the exact way to switch it back on
     */
    public synchronized String refusal(String label, ModuleManager.State state, boolean canManage) {
        String moduleId = owner(label);
        return moduleId == null ? null : refusalFor(moduleId, state, canManage);
    }

    /** The same for a module by its id. */
    public String refusalFor(String moduleId, ModuleManager.State state, boolean canManage) {
        if (state == ModuleManager.State.RUNNING) return null;
        ModuleDefinition module = registry.module(moduleId);
        if (state == ModuleManager.State.FAILED) {
            return module.displayName() + " could not start, so this command is unavailable."
                    + (canManage ? " Check the server log, then try /settings set " + module.enabledKey() + " on." : " Please tell a staff member.");
        }
        return module.displayName() + " is turned off on this server."
                + (canManage ? " Turn it on with /settings set " + module.enabledKey() + " on (its data was kept)." : "");
    }

    /** The commands owned by one module, in the order they were recorded. Used by help and settings screens. */
    public synchronized List<String> commandsOf(String moduleId) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : owners.entrySet()) if (e.getValue().equals(moduleId)) out.add(e.getKey());
        return out;
    }

    private String normalise(String label) {
        String l = label.toLowerCase(Locale.ROOT);
        if (l.startsWith("/")) l = l.substring(1);
        String prefix = namespace + ":";
        if (l.startsWith(prefix)) l = l.substring(prefix.length());
        return l;
    }
}
