package com.mcserver.discordbot.settings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.LongSupplier;

/**
 * Server profiles: built-in presets plus the owner's own, which can be cloned, edited, compared, exported, imported
 * and applied. No Minecraft types, so it is unit tested without a server.
 *
 * <p>Applying is always plan first: {@link #plan} lists every change and every problem and touches nothing;
 * {@link #apply} refuses a plan with problems or one that no longer matches the server. What an apply replaced is
 * saved before the first change, so {@link #undo} can put it back, except for values someone changed since.
 * All switches go through {@link SettingsAdmin}, so a module really starts or stops. Main thread only.
 */
public final class ProfileService {

    /** @param revision 0 for a built-in profile */
    public record Listing(ServerProfile profile, int revision, String by, long at) {
        public boolean builtIn() {
            return revision == 0;
        }
    }

    /** @param from null in a comparison when that side does not name the key; same for {@code to} */
    public record Change(String key, String from, String to) { }

    /**
     * @param changes  what applying would change, switch-offs first, then values, then switch-ons
     * @param problems reasons it cannot be applied; must be empty to apply
     * @param skipped  parts that will be left out because this server cannot use them
     */
    public record Plan(ServerProfile profile, int revision, List<Change> changes, List<String> problems, List<String> skipped) { }

    public record Outcome(List<String> changed, List<String> failed, List<String> kept) {
        public boolean ok() {
            return failed.isEmpty();
        }
    }

    public record Imported(int revision, List<String> skipped) { }

    private final SettingsAdmin admin;
    private final SettingsService settings;
    private final ModuleRegistry registry;
    private final ProfileStore store;
    private final LongSupplier epochSeconds;
    private final Map<String, ServerProfile> builtIns = new LinkedHashMap<>();

    public ProfileService(SettingsAdmin admin, SettingsService settings, ProfileStore store, LongSupplier epochSeconds) {
        this.admin = admin;
        this.settings = settings;
        this.registry = settings.registry();
        this.store = store;
        this.epochSeconds = epochSeconds;
        for (ServerProfile p : BuiltInProfiles.all(registry)) builtIns.put(p.id(), p);
    }

    // ---- reading -------------------------------------------------------------------------------------

    public List<Listing> list() {
        List<Listing> out = new ArrayList<>();
        for (ServerProfile p : builtIns.values()) out.add(new Listing(p, 0, "", 0));
        for (ProfileStore.Revision r : store.latest()) out.add(listing(r));
        return out;
    }

    /** The profile with this id (any case). */
    public Listing get(String id) {
        String wanted = id == null ? "" : id.toLowerCase(Locale.ROOT);
        for (Listing l : list()) if (l.profile().id().equals(wanted)) return l;
        throw new SettingException("Unknown profile: " + id + ". See /profiles list.");
    }

    private Listing listing(ProfileStore.Revision r) {
        return new Listing(ProfileCodec.decode(r.body(), registry).profile(), r.revision(), r.actor(), r.at());
    }

    public List<ProfileStore.Revision> versions(String id) {
        Listing l = get(id);
        return l.builtIn() ? List.of() : store.revisions(l.profile().id());
    }

    public String export(String id) {
        return ProfileCodec.encode(get(id).profile());
    }

    /** The current server as a profile's values: every Minecraft module switch and setting. */
    public Map<String, String> currentValues() {
        Map<String, String> out = new LinkedHashMap<>();
        for (SettingDefinition def : registry.settings()) {
            if (ProfileCodec.allowed(registry, def.key())) out.put(def.key(), settings.get(def.key()));
        }
        return out;
    }

    /** Differences from {@code a} to {@code b}; {@code "current"} means the server as it is now. */
    public List<Change> compare(String a, String b) {
        boolean live = a.equalsIgnoreCase("current") || b.equalsIgnoreCase("current");
        Map<String, String> left = valuesOf(a);
        Map<String, String> right = valuesOf(b);
        List<Change> out = new ArrayList<>();
        TreeSet<String> keys = new TreeSet<>(left.keySet());
        keys.addAll(right.keySet());
        for (String key : keys) {
            String l = left.get(key);
            String r = right.get(key);
            if (live && (l == null || r == null)) continue; // a profile leaves alone what it does not name
            if (l == null || !l.equals(r)) out.add(new Change(key, l, r));
        }
        return out;
    }

    private Map<String, String> valuesOf(String id) {
        return id.equalsIgnoreCase("current") ? currentValues() : get(id).profile().values();
    }

    // ---- editing -------------------------------------------------------------------------------------

    /** Copies any profile to a new id. */
    public int copy(String from, String newId, String name, String actor) {
        ServerProfile source = get(from).profile();
        return create(new ServerProfile(newId.toLowerCase(Locale.ROOT), name == null || name.isBlank() ? newId : name, source.description(),
                source.id(), source.values()), actor);
    }

    /** Saves the server as it is now as a new profile. */
    public int capture(String newId, String name, String actor) {
        return create(new ServerProfile(newId.toLowerCase(Locale.ROOT), name == null || name.isBlank() ? newId : name,
                "Saved from the running server.", "", currentValues()), actor);
    }

    /** Reads a profile file. {@code newId} may be null to use the id in the file. */
    public Imported importText(String text, String newId, String actor) {
        ProfileCodec.Decoded d = ProfileCodec.decode(text, registry);
        ServerProfile p = d.profile();
        if (newId != null) p = new ServerProfile(newId.toLowerCase(Locale.ROOT), p.name(), p.description(), p.basedOn(), p.values());
        return new Imported(create(p, actor), d.skipped());
    }

    private int create(ServerProfile profile, String actor) {
        if (profile.id().equals("current")) throw new SettingException("\"current\" means the running server; choose another id.");
        for (Listing l : list()) {
            if (l.profile().id().equals(profile.id())) throw new SettingException("There is already a profile called " + profile.id() + ".");
        }
        return store.save(profile.id(), ProfileCodec.encode(profile), actor, epochSeconds.getAsLong());
    }

    /** Sets one value ({@code raw} null = the profile leaves it alone). A bare module id means its switch. */
    public int edit(String id, String keyOrModule, String raw, String actor) {
        Listing l = own(id);
        String key = registry.module(keyOrModule.toLowerCase(Locale.ROOT)) != null ? keyOrModule.toLowerCase(Locale.ROOT) + ".enabled" : keyOrModule;
        String refusal = ProfileCodec.refusal(registry, key);
        if (refusal != null) throw new SettingException(key + " " + refusal + ".");
        Map<String, String> values = new LinkedHashMap<>(l.profile().values());
        if (raw == null) {
            if (values.remove(key) == null) throw new SettingException(l.profile().id() + " does not set " + key + ".");
        } else {
            SettingDefinition def = registry.setting(key);
            values.put(key, def.type().normalise(key, raw, def.min(), def.max()));
        }
        return store.save(l.profile().id(), ProfileCodec.encode(l.profile().withValues(values)), actor, epochSeconds.getAsLong());
    }

    /** Makes an old revision the current one, as a new revision. */
    public int revert(String id, int revision, String actor) {
        Listing l = own(id);
        ProfileStore.Revision old = store.revision(l.profile().id(), revision);
        if (old == null) throw new SettingException(l.profile().id() + " has no version " + revision + ".");
        return store.save(l.profile().id(), old.body(), actor, epochSeconds.getAsLong());
    }

    public void delete(String id) {
        store.delete(own(id).profile().id());
    }

    private Listing own(String id) {
        Listing l = get(id);
        if (l.builtIn()) throw new SettingException(l.profile().id() + " is built in and cannot be changed. Copy it first: /profiles clone " + l.profile().id() + " <new id>.");
        return l;
    }

    // ---- planning ------------------------------------------------------------------------------------

    public Plan plan(String id) {
        Listing l = get(id);
        List<Change> all = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Map<String, Boolean> on = new HashMap<>();
        for (ModuleDefinition m : registry.modules()) on.put(m.id(), settings.isModuleEnabled(m.id()));
        for (Map.Entry<String, String> e : l.profile().values().entrySet()) {
            String key = e.getKey();
            SettingDefinition def = registry.setting(key);
            if (def == null) continue; // decode already dropped unknown keys
            String now = settings.get(key);
            if (now.equals(e.getValue())) continue;
            if (key.equals(def.moduleId() + ".enabled")) {
                if (admin.row(def.moduleId()).status() == SettingsAdmin.Status.UNAVAILABLE) {
                    skipped.add(registry.module(def.moduleId()).displayName() + " is not available right now");
                    continue;
                }
                on.put(def.moduleId(), Boolean.parseBoolean(e.getValue()));
            }
            all.add(new Change(key, now, e.getValue()));
        }
        return new Plan(l.profile(), l.revision(), ordered(all), problems(on), skipped);
    }

    /** Broken dependencies and conflicts among modules that would be on. */
    private List<String> problems(Map<String, Boolean> on) {
        List<String> out = new ArrayList<>();
        for (ModuleDefinition m : registry.modules()) {
            if (!on.get(m.id())) continue;
            for (String need : registry.requirements(m.id())) {
                if (!on.get(need)) out.add(m.displayName() + " needs " + registry.module(need).displayName() + ", which would be off.");
            }
            for (String other : registry.conflicts(m.id())) {
                if (on.get(other) && m.id().compareTo(other) < 0 && registry.clash(m.id(), other, on.getOrDefault("worlds", false))) {
                    out.add(m.displayName() + " cannot run together with " + registry.module(other).displayName() + ".");
                }
            }
        }
        return out;
    }

    /** Switch-offs with dependents first, then plain values, then switch-ons with needed modules first. */
    private List<Change> ordered(List<Change> changes) {
        Map<String, Change> byKey = new LinkedHashMap<>();
        for (Change c : changes) byKey.put(c.key(), c);
        List<Change> off = new ArrayList<>();
        List<Change> on = new ArrayList<>();
        for (ModuleDefinition m : registry.modules()) {
            Change c = byKey.remove(m.enabledKey());
            if (c == null) continue;
            if (Boolean.parseBoolean(c.to())) on.add(c);
            else off.add(0, c);
        }
        List<Change> out = new ArrayList<>(off);
        out.addAll(byKey.values());
        out.addAll(on);
        return out;
    }

    // ---- applying ------------------------------------------------------------------------------------

    /** Applies a plan the owner has seen. Refused when anything it was based on has changed since. */
    public Outcome apply(Plan seen, String actor) {
        Plan now = plan(seen.profile().id());
        if (!now.equals(seen)) throw new SettingException("Something changed since the preview. Look at the new preview and confirm again.");
        if (!now.problems().isEmpty()) throw new SettingException("Fix these first: " + String.join(" ", now.problems()));
        if (now.changes().isEmpty()) return new Outcome(List.of(), List.of(), List.of());
        List<ProfileStore.Change> record = new ArrayList<>();
        for (Change c : now.changes()) record.add(new ProfileStore.Change(c.key(), settings.stored(c.key()), c.to()));
        store.recordApply(now.profile().id(), now.revision(), actor, epochSeconds.getAsLong(), record); // first, so undo always works
        List<String> changed = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        for (Change c : now.changes()) {
            ModuleManager.Result r = admin.set(c.key(), c.to(), actor);
            if (r.ok()) changed.add(describe(c));
            else failed.add(c.key() + ": " + r.message());
        }
        return new Outcome(changed, failed, List.of());
    }

    public ProfileStore.Apply lastApply() {
        return store.lastApply();
    }

    /** What {@link #undo} would do now: each value and what it goes back to. */
    public List<Change> undoPreview() {
        ProfileStore.Apply last = store.lastApply();
        if (last == null) throw new SettingException("There is no applied profile to undo.");
        List<Change> out = new ArrayList<>();
        for (ProfileStore.Change c : store.changes(last.id())) {
            SettingDefinition def = registry.setting(c.key());
            if (def == null || !settings.get(c.key()).equals(c.after())) continue;
            out.add(new Change(c.key(), c.after(), c.before() == null ? withoutOverride(def) : c.before()));
        }
        return ordered(out);
    }

    private String withoutOverride(SettingDefinition def) {
        return settings.withoutOverride(def.key());
    }

    /** Puts back what the last apply replaced, except values that were changed again since. */
    public Outcome undo(String actor) {
        ProfileStore.Apply last = store.lastApply();
        List<Change> back = undoPreview();
        Map<String, ProfileStore.Change> original = new LinkedHashMap<>();
        for (ProfileStore.Change c : store.changes(last.id())) original.put(c.key(), c);
        List<String> changed = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        for (Change c : back) {
            String before = original.remove(c.key()).before();
            // A switch goes through set even when it had no override, so dependency checks and order apply; then the override is dropped.
            ModuleManager.Result r = admin.set(c.key(), c.to(), actor);
            if (r.ok() && before == null) r = admin.reset(c.key(), actor);
            if (r.ok()) changed.add(describe(c));
            else failed.add(c.key() + ": " + r.message());
        }
        if (failed.isEmpty()) store.markUndone(last.id(), epochSeconds.getAsLong());
        return new Outcome(changed, failed, new ArrayList<>(original.keySet()));
    }

    /** "Homes: on -> off" or "hearts.max: 20 -> 15". */
    public String describe(Change c) {
        SettingDefinition def = registry.setting(c.key());
        String label = c.key().equals(def.moduleId() + ".enabled") ? registry.module(def.moduleId()).displayName() : c.key();
        return label + ": " + side(def, c.from()) + " -> " + side(def, c.to());
    }

    private static String side(SettingDefinition def, String value) {
        if (value == null) return "(not set)";
        String text = SettingsAdmin.displayValue(def, value);
        return text.length() > 60 ? text.substring(0, 57) + "..." : text;
    }
}
