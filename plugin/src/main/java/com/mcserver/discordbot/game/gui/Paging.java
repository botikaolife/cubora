package com.mcserver.discordbot.game.gui;

/** Page arithmetic for paged menus. Pure, so it is unit tested without a server. */
public final class Paging {

    /** Entries per page in a 6-row menu: everything above the bottom navigation row. */
    public static final int PER_PAGE = 45;

    private Paging() { }

    /** Number of pages for {@code total} entries; an empty list still has one (empty) page. */
    public static int pageCount(int total, int perPage) {
        if (perPage < 1) throw new IllegalArgumentException("perPage must be at least 1");
        return Math.max(1, (Math.max(0, total) + perPage - 1) / perPage);
    }

    /** Forces {@code page} into {@code 0..pages-1}. */
    public static int clamp(int page, int pages) {
        return Math.max(0, Math.min(page, Math.max(1, pages) - 1));
    }

    /** Index of the first entry on {@code page}. */
    public static int start(int page, int perPage) {
        return Math.max(0, page) * perPage;
    }
}
