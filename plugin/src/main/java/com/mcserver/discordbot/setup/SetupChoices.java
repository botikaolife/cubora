package com.mcserver.discordbot.setup;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What an admin answered in {@code /setup}. Kept per Discord server, so running {@code /setup} again starts from
 * these answers and any of them can be changed. Pure and immutable.
 *
 * @param uses    ticked parts, from {@link Theme#FEATURES}
 * @param look    id of the theme
 * @param removed keys of parts left out by hand
 * @param renames key to the admin's own name
 */
public record SetupChoices(Blueprint.Audience audience, Blueprint.Size size, Set<String> uses, String look,
                           Set<String> removed, Map<String, String> renames) {

    public static final String DEFAULT_LOOK = "classic";

    public SetupChoices {
        Set<String> known = new LinkedHashSet<>();
        for (String use : Theme.FEATURES) if (uses.contains(use)) known.add(use);
        uses = java.util.Collections.unmodifiableSet(known);
        removed = java.util.Collections.unmodifiableSet(new TreeSet<>(removed));
        renames = java.util.Collections.unmodifiableMap(new TreeMap<>(renames));
    }

    public static SetupChoices usual(Blueprint.Audience audience, Blueprint.Size size) {
        return new SetupChoices(audience, size, audience.usualUses(), DEFAULT_LOOK, Set.of(), Map.of());
    }

    /** Another audience also brings its usual parts. */
    public SetupChoices withAudience(Blueprint.Audience next) {
        return next == audience ? this : new SetupChoices(next, size, next.usualUses(), look, removed, renames);
    }

    public SetupChoices withSize(Blueprint.Size next) {
        return new SetupChoices(audience, next, uses, look, removed, renames);
    }

    public SetupChoices withUses(Collection<String> next) {
        return new SetupChoices(audience, size, new LinkedHashSet<>(next), look, removed, renames);
    }

    public SetupChoices withLook(String next) {
        return new SetupChoices(audience, size, uses, next, removed, renames);
    }

    /** These edits replace the old ones of the parts {@code base} has; edits of other parts are kept for later. */
    public SetupChoices withEdits(Theme base, CustomTheme edits) {
        CustomTheme before = editsFor(base);
        Set<String> left = new TreeSet<>(removed);
        left.removeAll(before.removed());
        left.addAll(edits.removed());
        Map<String, String> named = new TreeMap<>(renames);
        named.keySet().removeAll(before.renames().keySet());
        named.putAll(edits.renames());
        return new SetupChoices(audience, size, uses, look, left, named);
    }

    /**
     * The admin's own renames and left-out parts on top of the theme. A key this theme does not have is kept in the
     * answers but has no effect, so going from a big server to a small one and back loses nothing.
     *
     * @throws IllegalArgumentException in plain language when nothing usable is left
     */
    public Theme apply(Theme base) {
        CustomTheme edits = editsFor(base);
        if (edits.removed().isEmpty() && edits.renames().isEmpty()) return base;
        Theme edited = edits.apply(base);
        return new Theme(base.id(), base.name(), base.description(), edited.roles(), edited.categories(), edited.bindings());
    }

    /** Only the edits that name a part this theme has. */
    CustomTheme editsFor(Theme base) {
        Set<String> known = new TreeSet<>();
        for (CustomThemeEditor.Item item : new CustomThemeEditor(base).items()) known.add(item.key());
        Set<String> left = new TreeSet<>(removed);
        left.retainAll(known);
        Map<String, String> named = new TreeMap<>(renames);
        named.keySet().retainAll(known);
        return new CustomTheme(base.id(), left, named);
    }

    /** One setting per line. */
    public String encode() {
        StringBuilder out = new StringBuilder("audience=").append(audience.key())
                .append("\nsize=").append(size.key())
                .append("\nuses=").append(String.join(",", uses))
                .append("\nlook=").append(look)
                .append("\nremove=").append(String.join(",", removed));
        renames.forEach((key, name) -> out.append("\nrename.").append(key).append('=').append(name));
        return out.toString();
    }

    /** The saved answers, or null when there are none or they cannot be read (then the questions are asked again). */
    public static SetupChoices decode(String text) {
        if (text == null || text.isBlank()) return null;
        Map<String, String> values = new TreeMap<>();
        for (String line : text.split("\n")) {
            int eq = line.indexOf('=');
            if (eq > 0) values.put(line.substring(0, eq), line.substring(eq + 1));
        }
        Blueprint.Audience audience = null;
        for (Blueprint.Audience a : Blueprint.Audience.values()) if (a.key().equals(values.get("audience"))) audience = a;
        Blueprint.Size size = null;
        for (Blueprint.Size s : Blueprint.Size.values()) if (s.key().equals(values.get("size"))) size = s;
        if (audience == null || size == null) return null;
        Map<String, String> renames = new TreeMap<>();
        values.forEach((key, name) -> {
            if (key.startsWith("rename.")) renames.put(key.substring("rename.".length()), name);
        });
        return new SetupChoices(audience, size, list(values.get("uses")), values.getOrDefault("look", DEFAULT_LOOK),
                list(values.get("remove")), renames);
    }

    private static Set<String> list(String joined) {
        Set<String> out = new LinkedHashSet<>();
        if (joined != null) for (String part : joined.split(",")) if (!part.isBlank()) out.add(part);
        return out;
    }
}
