package com.mcserver.discordbot.settings;

import java.util.List;

/** The MAJOR-VIII modules: health, backups, security, join protection and personal data. Each works without the others. All ship switched off. */
public final class OpsModules {

    /** Ids in registration order. */
    public static final List<String> IDS = List.of("health", "backups", "security", "joinguard", "privacy");

    /** Actions in the audit trail that a second person should look at. A trailing star stands for any ending. */
    public static final String SENSITIVE = "ban,unban,rollback,maintenance-*,profile-*,whitelist-*,appeal-*,clan-*,faction-*,island-delete,plot-owner,plot-reset,hearts-*,lives-*,"
            + "crate.give,bundle.give,custom.*,automation.run,group.*,chestshop.*,backup.delete,backup.restore,privacy.approve,privacy.export,datamove.*,remote.*,staffunlink,money.*,ranksync.*,modsync.*";

    private OpsModules() { }

    static void register(ModuleRegistry r) {
        module(r, "health", "Server health", "Lag, memory, players and trends, with alerts for staff: /health.");
        integer(r, "health.snapshot-minutes", 5, 1, 60, "Minutes between the points of the trend.");
        integer(r, "health.keep-days", 14, 1, 365, "Days the trend is kept. The totals per day are kept for a year.");
        bool(r, "health.count-messages", false, "Also counts chat messages per day. Only the number is kept, never the text or who wrote it.");
        bool(r, "health.alerts", true, "Tells staff when something is wrong. The switches below choose what.");
        integer(r, "health.cooldown-minutes", 60, 1, 1440, "Shortest time between two alerts about the same thing.");
        integer(r, "health.alert-tps", 15, 0, 20, "Alert when the TPS stays below this (0 = off).");
        integer(r, "health.alert-memory-percent", 95, 0, 100, "Alert when memory stays above this percent (0 = off).");
        integer(r, "health.alert-minutes", 3, 1, 60, "Minutes lag or full memory must last before the alert.");
        integer(r, "health.alert-disk-gb", 2, 0, 10_000, "Alert when less than this many GB are free on the disk (0 = off).");
        integer(r, "health.alert-freeze-seconds", 20, 0, 600, "Alert on Discord when the server hangs this long with players on (0 = off).");
        bool(r, "health.alert-crash", true, "Alert at the next start when the server did not stop properly.");
        integer(r, "health.alert-punishments", 15, 0, 1000, "Alert when staff and AutoMod punish this often in an hour (0 = off).");
        integer(r, "health.alert-activity-percent", 50, 0, 100, "Alert when a day has this many percent fewer or more players than usual (0 = off).");

        module(r, "backups", "Backups", "Scheduled and checked copies of Minecord's data and the worlds: /backup.");
        integer(r, "backups.every-hours", 24, 0, 720, "Hours between automatic backups (0 = only by hand).");
        bool(r, "backups.worlds", false, "Automatic backups contain the worlds too. That can take a lot of space.");
        integer(r, "backups.keep", 7, 1, 1000, "Automatic backups to keep. The oldest go when a new one is good; those made by hand stay.");
        integer(r, "backups.min-free-gb", 2, 0, 10_000, "A backup is not made when less than this many GB would stay free.");

        module(r, "security", "Security review", "Who has staff access, what staff did, and warnings to look at: /security.");
        integer(r, "security.review-days", 90, 1, 3650, "Days after which someone's staff access should be looked at again.");
        integer(r, "security.inactive-days", 30, 1, 3650, "Points out staff who were away this many days.");
        r.define(SettingDefinition.string("security.sensitive-actions", "security", SENSITIVE, 1000, null, "Actions from /audit that someone should look at, comma separated; * at the end = any ending."));
        integer(r, "security.action-days", 14, 1, 365, "Days an action waits to be looked at before it leaves the list.");
        bool(r, "security.self-review", false, "Staff may tick off their own actions and access. Useful when you are alone.");
        integer(r, "security.staff-burst", 10, 0, 1000, "Warns when one staff member punishes this often in 10 minutes (0 = off).");
        integer(r, "security.report-count", 3, 0, 100, "Warns when this many different players report someone in a day (0 = off).");
        integer(r, "security.money-given", 1_000_000, 0, 1_000_000_000_000L, "Warns when one staff member hands out this much money in a day (0 = off).");
        bool(r, "security.shared-address", false, "Warns when someone joins from the address of a banned player. Keeps a scrambled form of addresses.");
        integer(r, "security.address-days", 30, 1, 365, "Days those scrambled addresses are kept.");

        module(r, "joinguard", "Join protection", "Notices floods of new players and bot spam, and can close the door: /joinguard.");
        integer(r, "joinguard.joins", 8, 2, 1000, "New players that count as a flood.");
        integer(r, "joinguard.seconds", 30, 5, 600, "Within this many seconds.");
        bool(r, "joinguard.auto-lock", false, "A flood closes the server for players who were never here, for a while. Nobody is banned.");
        integer(r, "joinguard.lock-minutes", 10, 1, 1440, "Minutes the door stays closed.");
        integer(r, "joinguard.per-address", 0, 0, 1000, "Most players from one address at once (0 = no limit). Leave it at 0 behind a proxy without IP forwarding.");
        bool(r, "joinguard.waves", true, "Stops the same message when several players send it.");
        integer(r, "joinguard.wave-players", 3, 2, 100, "Players that make it a wave.");
        integer(r, "joinguard.wave-seconds", 20, 5, 600, "Within this many seconds.");
        integer(r, "joinguard.newcomer-minutes", 10, 0, 10_000, "Players who played less than this can't send links (0 = off).");

        module(r, "privacy", "Personal data", "Players see, export or delete their own data; staff decide and set how long it is kept: /mydata.");
        bool(r, "privacy.export", true, "Players may ask for a copy of their data.");
        bool(r, "privacy.delete", true, "Players may ask to have their data deleted. Staff approve every request.");
        integer(r, "privacy.keep-audit-days", 0, 0, 3650, "Days staff actions stay in the audit trails (0 = always).");
        integer(r, "privacy.keep-money-days", 0, 0, 3650, "Days payments and trades stay in the logs (0 = always).");
        integer(r, "privacy.keep-report-days", 0, 0, 3650, "Days closed reports and decided appeals are kept (0 = always).");
        integer(r, "privacy.keep-punishment-days", 0, 0, 3650, "Days punishments that are over are kept (0 = always).");
        integer(r, "privacy.keep-link-days", 0, 0, 3650, "Days the history of Discord links is kept (0 = always).");
    }

    private static void module(ModuleRegistry r, String id, String name, String description) {
        r.register(new ModuleDefinition(id, name, description, ModuleSide.MINECRAFT, false, "gameplay." + id + ".enabled"));
    }

    private static void integer(ModuleRegistry r, String key, long def, long min, long max, String description) {
        r.define(SettingDefinition.integer(key, key.substring(0, key.indexOf('.')), def, min, max, null, description));
    }

    private static void bool(ModuleRegistry r, String key, boolean def, String description) {
        r.define(SettingDefinition.bool(key, key.substring(0, key.indexOf('.')), def, null, description));
    }
}
