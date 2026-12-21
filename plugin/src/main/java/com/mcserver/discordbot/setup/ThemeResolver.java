package com.mcserver.discordbot.setup;

import java.util.List;

/**
 * Turns a theme id into a {@link Theme}. A shipped id is looked up in the loaded themes; the id
 * {@link CustomTheme#ID} is built from the server's saved layout and its base theme. Pure: the saved text
 * is passed in, so nothing here touches the database. A problem is always named in plain language and
 * never replaced by a guess: a layout whose base is gone or has changed is reported, not silently built
 * from something else.
 *
 * @param theme   the theme to build, or null
 * @param problem why there is none, or null when {@code theme} is set
 */
public record ThemeResolver(Theme theme, String problem) {

    public static ThemeResolver resolve(String themeId, List<Theme> shipped, String savedCustom) {
        if (themeId == null || themeId.isBlank()) return failed("No theme was chosen.");
        if (!themeId.equals(CustomTheme.ID)) {
            Theme found = find(shipped, themeId);
            return found == null ? failed("That theme doesn't exist any more.") : new ThemeResolver(found, null);
        }
        if (savedCustom == null) return failed("This server has no saved custom layout.");
        CustomTheme custom;
        try {
            custom = CustomTheme.decode(savedCustom);
        } catch (IllegalArgumentException e) {
            return failed("The saved custom layout is damaged: " + e.getMessage() + ".");
        }
        Theme base = find(shipped, custom.baseId());
        if (base == null) {
            return failed("The saved custom layout is based on the " + custom.baseId() + " theme, which is not installed any more.");
        }
        try {
            return new ThemeResolver(custom.apply(base), null);
        } catch (IllegalArgumentException e) {
            return failed("The saved custom layout no longer fits the " + custom.baseId() + " theme: " + e.getMessage() + ".");
        }
    }

    private static Theme find(List<Theme> shipped, String id) {
        for (Theme theme : shipped) if (theme.id().equals(id)) return theme;
        return null;
    }

    private static ThemeResolver failed(String problem) {
        return new ThemeResolver(null, problem);
    }
}
