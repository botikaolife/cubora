package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.db.Database;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;

/** How long records are kept, when the owner set a limit. Nothing is deleted while a limit is 0. Blocking. */
final class Retention {

    /** @param old which rows may go; the first ? is the time before which they are old, a second one is the time now */
    private record Rule(String setting, String title, String table, String old) { }

    private static final long DAY = 86_400;
    /** Moving a link to another account can have a waiting time of up to 30 days, which is read from the history. */
    private static final long LINK_DAYS = 31;

    /** Mutes and bans that still count never go, however old they are. */
    private static final String OVER = "created_at < ? AND (revoked_at IS NOT NULL OR (expires_at IS NOT NULL AND expires_at < ?) OR (expires_at IS NULL AND kind NOT IN ('MUTE', 'BAN')))";

    private static final List<Rule> RULES = List.of(
            new Rule("privacy.keep-audit-days", "staff actions", "mc_audit", "created_at < ?"),
            new Rule("privacy.keep-audit-days", "staff actions on Discord", "admin_audit", "created_at < ?"),
            new Rule("privacy.keep-audit-days", "staff actions in the community", "dc_audit", "created_at < ?"),
            new Rule("privacy.keep-audit-days", "signals that were looked at", "mc_signals", "status <> 'OPEN' AND created_at < ?"),
            new Rule("privacy.keep-audit-days", "looks at staff actions", "mc_action_reviews", "created_at < ?"),
            new Rule("privacy.keep-money-days", "payments", "eco_log", "created_at < ?"),
            new Rule("privacy.keep-money-days", "trades", "trade_log", "created_at < ?"),
            new Rule("privacy.keep-money-days", "payments from Discord", "dc_payments", "created_at < ?"),
            new Rule("privacy.keep-report-days", "closed reports", "mc_reports", "status = 'CLOSED' AND updated_at < ?"),
            new Rule("privacy.keep-report-days", "decided appeals", "mc_appeals", "status <> 'OPEN' AND created_at < ?"),
            new Rule("privacy.keep-punishment-days", "mutes and warnings that are over", "mc_punishments", OVER),
            new Rule("privacy.keep-punishment-days", "kicks and bans that are over", "mc_sanctions", OVER),
            new Rule("privacy.keep-link-days", "earlier Discord links", "mc_link_history", "created_at < ?"));

    private Retention() { }

    /** What is too old now, by title; only what has a limit. */
    static Map<String, Integer> preview(Database db, ToLongFunction<String> days, long now) {
        return each(db, days, now, false);
    }

    static Map<String, Integer> clean(Database db, ToLongFunction<String> days, long now) {
        return each(db, days, now, true);
    }

    private static Map<String, Integer> each(Database db, ToLongFunction<String> days, long now, boolean delete) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Rule r : RULES) {
            long keep = days.applyAsLong(r.setting());
            if (keep <= 0) continue;
            if (r.table().equals("mc_link_history")) keep = Math.max(keep, LINK_DAYS);
            long before = now - keep * DAY;
            Object[] args = r.old().chars().filter(c -> c == '?').count() == 2 ? new Object[]{before, now} : new Object[]{before};
            Integer n = delete ? Integer.valueOf(db.update("DELETE FROM " + r.table() + " WHERE " + r.old(), args))
                    : db.queryOne("SELECT COUNT(*) FROM " + r.table() + " WHERE " + r.old(), x -> x.getInt(1), args);
            out.put(r.title(), n == null ? 0 : n);
        }
        return out;
    }
}
