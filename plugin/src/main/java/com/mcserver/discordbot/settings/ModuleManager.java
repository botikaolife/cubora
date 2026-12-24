package com.mcserver.discordbot.settings;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Starts and stops modules according to their {@code <id>.enabled} setting.
 * A disabled module is never enabled, so it registers nothing; its data is never touched here.
 */
public final class ModuleManager {

    public enum State { DISABLED, RUNNING, FAILED }

    /** Outcome of a switch request. {@code message} is safe to show to the person who asked. */
    public record Result(boolean ok, String message) { }

    private final ModuleRegistry registry;
    private final SettingsService settings;
    private final Consumer<String> warn;
    private final Map<String, ModuleLifecycle> lifecycles = new LinkedHashMap<>();
    private final Map<String, State> states = new LinkedHashMap<>();
    private final Map<String, String> reasons = new LinkedHashMap<>();
    private final List<java.util.function.BiConsumer<String, State>> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * Called with (module id, new state) whenever a module's state actually changes, on the thread that changed it.
     * Used to refresh what players can see (command lists). A listener that throws is logged and ignored.
     */
    public void onStateChange(java.util.function.BiConsumer<String, State> listener) {
        listeners.add(listener);
    }

    public ModuleManager(ModuleRegistry registry, SettingsService settings, Consumer<String> warn) {
        this.registry = registry;
        this.settings = settings;
        this.warn = warn;
    }

    /** Attaches the start/stop behaviour of a registered module. Call before {@link #start()}. */
    public synchronized void bind(String moduleId, ModuleLifecycle lifecycle) {
        if (registry.module(moduleId) == null) throw new IllegalStateException("Module not registered: " + moduleId);
        if (lifecycles.putIfAbsent(moduleId, lifecycle) != null) throw new IllegalStateException("Module already bound: " + moduleId);
        states.put(moduleId, State.DISABLED);
    }

    /** Enables every bound module whose setting is on, in registration order. One failing module does not stop the others. */
    public synchronized void start() {
        startMatching(null);
    }

    /**
     * Like {@link #start()} but only for modules of one side. The Minecraft half comes up first and the Discord half
     * only if there is a bot token, so each half starts its own modules and never touches the other's.
     */
    public synchronized void start(ModuleSide side) {
        if (side == null) throw new IllegalArgumentException("side required");
        startMatching(side);
    }

    private void startMatching(ModuleSide side) {
        for (ModuleDefinition module : registry.modules()) {
            if (side != null && module.side() != side) continue;
            if (!lifecycles.containsKey(module.id())) continue;
            if (states.get(module.id()) == State.RUNNING) continue;
            if (settings.isModuleEnabled(module.id())) tryEnable(module.id());
        }
    }

    /**
     * Brings every bound module in line with its current setting: starts those that should be on and are not
     * running, stops those that should be off and are running. Used after config.yml is reloaded, because the
     * legacy {@code gameplay.<x>.enabled} paths may have changed. A module that fails to start is tried again.
     */
    public synchronized void reconcile() {
        // Stops first, dependents before what they need; then starts, needed modules before their dependents.
        List<ModuleDefinition> reversed = new ArrayList<>(registry.modules());
        java.util.Collections.reverse(reversed);
        for (ModuleDefinition module : reversed) {
            String id = module.id();
            if (!lifecycles.containsKey(id) || states.get(id) != State.RUNNING) continue;
            boolean wanted = settings.isModuleEnabled(id);
            boolean needsStopping = !wanted || !requirementsWanted(id);
            if (needsStopping) {
                tryDisable(id);
                String missing = missingRequirement(id);
                if (wanted && missing != null) blocked(id, missing);
            }
        }
        for (ModuleDefinition module : registry.modules()) {
            String id = module.id();
            if (!lifecycles.containsKey(id)) continue;
            if (settings.isModuleEnabled(id) && states.get(id) != State.RUNNING) tryEnable(id);
        }
    }

    private boolean requirementsWanted(String id) {
        for (String need : registry.requirements(id)) if (!settings.isModuleEnabled(need)) return false;
        return true;
    }

    /** Disables every running module in reverse registration order. Errors are logged, never thrown. */
    public synchronized void shutdown() {
        List<ModuleDefinition> reversed = new ArrayList<>(registry.modules());
        java.util.Collections.reverse(reversed);
        for (ModuleDefinition module : reversed) {
            if (states.get(module.id()) == State.RUNNING) tryDisable(module.id());
        }
    }

    /**
     * Switches a module on or off now and stores the choice. If the module fails to start, the stored choice is
     * put back to what it was, so a restart does not hit the same failure.
     */
    public synchronized Result setEnabled(String moduleId, boolean enabled, String actor) {
        ModuleDefinition module = registry.module(moduleId);
        if (module == null) return new Result(false, "Unknown module: " + moduleId);
        if (!lifecycles.containsKey(moduleId)) return new Result(false, module.displayName() + " is not available in this build.");
        State now = states.get(moduleId);
        if (enabled && now == State.RUNNING) return new Result(true, module.displayName() + " is already on.");
        if (!enabled && now != State.RUNNING && !settings.isModuleEnabled(moduleId)) {
            return new Result(true, module.displayName() + " is already off.");
        }
        if (enabled) {
            String missing = missingRequirement(moduleId);
            if (missing != null) {
                ModuleDefinition need = registry.module(missing);
                return new Result(false, module.displayName() + " needs " + need.displayName() + ", which is off. Turn it on first with /settings set "
                        + need.enabledKey() + " on. Nothing was changed.");
            }
            String clash = runningConflict(moduleId);
            if (clash != null) {
                ModuleDefinition other = registry.module(clash);
                return new Result(false, module.displayName() + " cannot run together with " + other.displayName() + ". Turn that off first with /settings set "
                        + other.enabledKey() + " off. Nothing was changed.");
            }
        } else {
            List<String> blocking = runningDependents(moduleId);
            if (!blocking.isEmpty()) {
                List<String> names = blocking.stream().map(id -> registry.module(id).displayName()).toList();
                return new Result(false, String.join(", ", names) + (names.size() == 1 ? " needs " : " need ") + module.displayName()
                        + ". Turn " + (names.size() == 1 ? "it" : "them") + " off first. Nothing was changed.");
            }
        }

        String key = module.enabledKey();
        String previous = settings.stored(key);
        settings.set(key, Boolean.toString(enabled), actor);
        if (enabled) {
            if (!tryEnable(moduleId)) {
                settings.restore(key, previous, actor);
                return new Result(false, module.displayName() + " could not start (see the server log). The setting was not changed.");
            }
            return new Result(true, module.displayName() + " is now on. Its data was kept.");
        }
        if (now == State.RUNNING) tryDisable(moduleId);
        else {
            reasons.remove(moduleId);
            setState(moduleId, State.DISABLED);
        }
        return new Result(true, module.displayName() + " is now off. Its data was kept.");
    }

    /** True when this build attached start/stop behaviour to the module (Discord modules are not bound without a bot token). */
    public synchronized boolean isBound(String moduleId) {
        return lifecycles.containsKey(moduleId);
    }

    public synchronized State state(String moduleId) {
        State s = states.get(moduleId);
        return s == null ? State.DISABLED : s;
    }

    /**
     * Why a module is not running although it is switched on (a needed module is off, or it threw while starting);
     * null when there is nothing to explain. Safe to show to staff.
     */
    public synchronized String reason(String moduleId) {
        return reasons.get(moduleId);
    }

    /** The first required module that is not running, or null when every requirement is met. */
    public synchronized String missingRequirement(String moduleId) {
        for (String need : registry.requirements(moduleId)) {
            if (states.get(need) != State.RUNNING) return need;
        }
        return null;
    }

    /** The first running module that cannot run together with {@code moduleId}, or null. */
    public synchronized String runningConflict(String moduleId) {
        boolean several = registry.module("worlds") != null && settings.isModuleEnabled("worlds");
        for (String other : registry.conflicts(moduleId)) if (states.get(other) == State.RUNNING && registry.clash(moduleId, other, several)) return other;
        return null;
    }

    /** Running modules that require {@code moduleId}. */
    public synchronized List<String> runningDependents(String moduleId) {
        List<String> out = new ArrayList<>();
        for (String dependent : registry.dependents(moduleId)) if (states.get(dependent) == State.RUNNING) out.add(dependent);
        return out;
    }

    public synchronized boolean isRunning(String moduleId) {
        return state(moduleId) == State.RUNNING;
    }

    private boolean tryEnable(String id) {
        String missing = missingRequirement(id);
        if (missing != null) {
            blocked(id, missing);
            return false;
        }
        String clash = runningConflict(id);
        if (clash != null) {
            reasons.put(id, "it cannot run together with " + registry.module(clash).displayName() + ", which is running");
            setState(id, State.FAILED);
            warn.accept("Module " + id + " was not started: it cannot run together with " + clash + ".");
            return false;
        }
        try {
            lifecycles.get(id).enable();
            reasons.remove(id);
            setState(id, State.RUNNING);
            return true;
        } catch (Exception | LinkageError e) {
            reasons.put(id, "it failed to start (" + e.getClass().getSimpleName() + ")");
            setState(id, State.FAILED);
            warn.accept("Module " + id + " failed to start: " + e);
            return false;
        }
    }

    private void blocked(String id, String missing) {
        ModuleDefinition need = registry.module(missing);
        reasons.put(id, "it needs " + (need == null ? missing : need.displayName()) + ", which is not running");
        setState(id, State.FAILED);
        warn.accept("Module " + id + " was not started: it needs " + missing + ", which is not running.");
    }

    private void tryDisable(String id) {
        try {
            lifecycles.get(id).disable();
            reasons.remove(id);
            setState(id, State.DISABLED);
        } catch (Exception | LinkageError e) {
            // Treated as off: the module was asked to stop, and keeping it "running" would hide the problem.
            setState(id, State.FAILED);
            warn.accept("Module " + id + " failed to stop cleanly: " + e);
        }
    }

    private void setState(String id, State next) {
        State previous = states.put(id, next);
        if (previous == next) return;
        for (java.util.function.BiConsumer<String, State> listener : listeners) {
            try {
                listener.accept(id, next);
            } catch (RuntimeException e) {
                warn.accept("Module state listener failed for " + id + ": " + e);
            }
        }
    }
}
