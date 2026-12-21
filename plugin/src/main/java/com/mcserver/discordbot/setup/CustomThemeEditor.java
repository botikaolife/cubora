package com.mcserver.discordbot.setup;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The draft a server owner edits in the wizard before saving a {@link CustomTheme}: leave items out, rename
 * them, see what the result would be. Pure state, no Discord types, so every rule is unit tested. Nothing is
 * saved or built from here: {@link #toCustomTheme()} gives the value to hand to {@code CustomThemeStore}, and
 * {@link #preview()} runs the same {@link CustomTheme#apply} the builder will use, so the preview and the
 * build cannot disagree.
 */
public final class CustomThemeEditor {

    /** Discord allows 25 options in one select menu. */
    public static final int PAGE_SIZE = 25;

    public enum Kind { ROLE, CATEGORY, CHANNEL }

    /**
     * One row of the item list.
     *
     * @param parentKey     the category a channel sits in, else null
     * @param name          the name it would get now (the new name when renamed)
     * @param baseName      the name the base theme gives it
     * @param removed       left out on purpose
     * @param removedByParent a channel whose category is left out: it goes too, though it was not ticked itself
     */
    public record Item(String key, Kind kind, String parentKey, String name, String baseName,
                       boolean removed, boolean removedByParent) {
        public boolean renamed() {
            return !name.equals(baseName);
        }

        public boolean gone() {
            return removed || removedByParent;
        }
    }

    /** What the draft would build: the theme, or the plain-language reason it cannot be built. */
    public record Preview(Theme theme, String problem) { }

    private final Theme base;
    private final Set<String> removed = new TreeSet<>();
    private final Map<String, String> renames = new TreeMap<>();
    private String notice;

    /** A fresh draft of the base theme: nothing left out, nothing renamed. */
    public CustomThemeEditor(Theme base) {
        if (base.id().equals(CustomTheme.ID)) throw new IllegalArgumentException("a custom theme cannot be based on itself");
        this.base = base;
    }

    /**
     * Opens the draft for a base theme, continuing the saved layout when it is for the same theme and still
     * fits it. A saved layout that is damaged, for another theme, or names items the theme no longer has is not
     * guessed at: the draft starts fresh and {@link #notice()} says why.
     */
    public static CustomThemeEditor open(Theme base, String savedRaw) {
        CustomThemeEditor editor = new CustomThemeEditor(base);
        if (savedRaw == null || savedRaw.isBlank()) return editor;
        CustomTheme saved;
        try {
            saved = CustomTheme.decode(savedRaw);
        } catch (IllegalArgumentException e) {
            editor.notice = "The saved layout is damaged (" + e.getMessage() + "), so this draft starts from the plain " + base.name() + " theme.";
            return editor;
        }
        if (!saved.baseId().equals(base.id())) return editor; // a layout for another theme is simply not this one
        Set<String> known = new TreeSet<>();
        for (Item item : editor.items()) known.add(item.key());
        Set<String> unknown = new TreeSet<>(saved.removed());
        unknown.addAll(saved.renames().keySet());
        unknown.removeAll(known);
        if (!unknown.isEmpty()) {
            editor.notice = "The saved layout mentions " + String.join(", ", unknown) + ", which the " + base.name()
                    + " theme no longer has, so this draft starts from the plain theme.";
            return editor;
        }
        editor.removed.addAll(saved.removed());
        editor.renames.putAll(saved.renames());
        return editor;
    }

    public Theme base() {
        return base;
    }

    /** Why a saved layout was not carried over, or null. */
    public String notice() {
        return notice;
    }

    // --- editing -------------------------------------------------------------------------------------

    /** Leaves the item out, or puts it back. @return true when it is left out afterwards. @throws IllegalArgumentException for an unknown key */
    public boolean toggleRemoved(String key) {
        requireKnown(key);
        if (!removed.remove(key)) {
            removed.add(key);
            return true;
        }
        return false;
    }

    /**
     * Gives the item a new name. The same name as the base theme's clears the rename. On a bad name nothing
     * changes. @throws IllegalArgumentException with a plain-language reason
     */
    public void rename(String key, String newName) {
        requireKnown(key);
        if (newName == null) throw new IllegalArgumentException("the new name for " + key + " is empty");
        Map<String, String> next = new TreeMap<>(renames);
        next.put(key, newName);
        new CustomTheme(base.id(), removed, next); // validates the name exactly as saving will
        String trimmed = newName.trim();
        Theme.Kind channelKind = channelKindOf(key);
        String effective = channelKind == null ? trimmed : Theme.channelName(trimmed, channelKind);
        if (effective.equals(baseNameOf(key))) renames.remove(key);
        else renames.put(key, trimmed);
    }

    public void clearRename(String key) {
        requireKnown(key);
        renames.remove(key);
    }

    /** Back to the plain base theme. */
    public void reset() {
        removed.clear();
        renames.clear();
    }

    /** True when the draft is the plain base theme. */
    public boolean isUnchanged() {
        return removed.isEmpty() && renames.isEmpty();
    }

    // --- reading -------------------------------------------------------------------------------------

    /** Every role, category and channel of the base theme in display order: roles, then each category followed by its channels. */
    public List<Item> items() {
        List<Item> out = new ArrayList<>();
        for (Theme.RoleDef role : base.roles()) {
            out.add(item(role.key(), Kind.ROLE, null, role.name(), false, null));
        }
        for (Theme.CategoryDef category : base.categories()) {
            boolean categoryGone = removed.contains(category.key());
            out.add(item(category.key(), Kind.CATEGORY, null, category.name(), false, null));
            for (Theme.ChannelDef channel : category.channels()) {
                out.add(item(channel.key(), Kind.CHANNEL, category.key(), channel.name(), categoryGone, channel.kind()));
            }
        }
        return out;
    }

    public int pageCount() {
        return Math.max(1, (items().size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    /** One page of {@link #items()}; a page number out of range is clamped. */
    public List<Item> page(int page) {
        List<Item> all = items();
        int clamped = Math.max(0, Math.min(page, pageCount() - 1));
        int from = clamped * PAGE_SIZE;
        return all.subList(from, Math.min(all.size(), from + PAGE_SIZE));
    }

    public Item item(String key) {
        requireKnown(key);
        for (Item item : items()) if (item.key().equals(key)) return item;
        throw new IllegalStateException("unreachable: " + key);
    }

    /** What the draft would build, or why it cannot be built (for example no staff role left). */
    public Preview preview() {
        try {
            return new Preview(toCustomTheme().apply(base), null);
        } catch (IllegalArgumentException e) {
            return new Preview(null, e.getMessage());
        }
    }

    /** The value to save. @throws IllegalArgumentException when the draft would not build: nothing unusable is ever saved */
    public CustomTheme toCustomTheme() {
        CustomTheme custom = new CustomTheme(base.id(), removed, renames);
        custom.apply(base);
        return custom;
    }

    // --- text for the screens ------------------------------------------------------------------------

    /** The label of one item in a select menu or list: kind symbol, name, and what was changed. At most 100 characters. */
    public static String label(Item item) {
        String symbol = switch (item.kind()) {
            case ROLE -> "🎭";
            case CATEGORY -> "📁";
            case CHANNEL -> "#";
        };
        StringBuilder text = new StringBuilder(symbol).append(' ').append(item.name());
        if (item.removed()) text.append(" (left out)");
        else if (item.removedByParent()) text.append(" (left out with its category)");
        else if (item.renamed()) text.append(" (was ").append(item.baseName()).append(')');
        return text.length() <= 100 ? text.toString() : text.substring(0, 99) + "…";
    }

    /** One line saying how far the draft differs from the base theme. */
    public String summary() {
        if (isUnchanged()) return "No changes yet: this is the plain " + base.name() + " theme.";
        long gone = items().stream().filter(Item::gone).count();
        return removed.size() + " left out (" + gone + " items gone in all), " + renames.size() + " renamed.";
    }

    // --- helpers -------------------------------------------------------------------------------------

    /** @param channelKind set for a channel: its new name is cut down the way the builder will, so the list shows the real result */
    private Item item(String key, Kind kind, String parent, String baseName, boolean parentGone, Theme.Kind channelKind) {
        String rename = renames.get(key);
        String name = rename == null ? baseName : channelKind == null ? rename : Theme.channelName(rename, channelKind);
        return new Item(key, kind, parent, name, baseName, removed.contains(key), parentGone && !removed.contains(key));
    }

    private String baseNameOf(String key) {
        for (Theme.RoleDef r : base.roles()) if (r.key().equals(key)) return r.name();
        for (Theme.CategoryDef c : base.categories()) {
            if (c.key().equals(key)) return c.name();
            for (Theme.ChannelDef ch : c.channels()) if (ch.key().equals(key)) return ch.name();
        }
        throw new IllegalArgumentException(base.name() + " has no " + key);
    }

    private Theme.Kind channelKindOf(String key) {
        for (Theme.CategoryDef c : base.categories()) {
            for (Theme.ChannelDef ch : c.channels()) if (ch.key().equals(key)) return ch.kind();
        }
        return null;
    }

    private void requireKnown(String key) {
        baseNameOf(key);
    }
}
