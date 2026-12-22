package com.mcserver.discordbot.settings;

import com.mcserver.discordbot.game.arena.GameKind;
import com.mcserver.discordbot.game.gameevent.EventType;

import java.util.List;

/** The MAJOR-VI modules: arenas with minigames, and server events. Each works without the other. Both ship switched off. */
public final class PlayModules {

    /** Ids in registration order. */
    public static final List<String> IDS = List.of("arenas", "gameevents");

    private PlayModules() { }

    static void register(ModuleRegistry r) {
        module(r, "arenas", "Arenas and minigames", "Duels, sumo, spleef, TNT run, parkour, hide and seek, team games: /arena, /duel.");
        for (GameKind g : GameKind.values()) bool(r, g.settingKey(), true, g.label + " can be played.");
        integer(r, "arenas.start-seconds", 20, 3, 600, "Seconds a queue waits for more players once there are enough.");
        integer(r, "arenas.countdown-seconds", 5, 1, 30, "Seconds players stand still before a match starts.");
        integer(r, "arenas.hide-seconds", 30, 5, 300, "Hide and seek: seconds to hide before the seekers may move.");
        integer(r, "arenas.respawn-seconds", 4, 1, 60, "Team games with points: seconds before a beaten player comes back.");
        integer(r, "arenas.flag-return-seconds", 20, 1, 300, "Capture the flag: seconds before a dropped flag goes home by itself.");
        bool(r, "arenas.watch-after-out", true, "Players who are out watch the rest of the match (otherwise they go back at once).");
        bool(r, "arenas.announce", true, "Tells everyone who won, and that a queue waits for players.");
        bool(r, "arenas.protect", true, "Nobody can build in an arena outside a match, and explosions do no damage there.");
        r.define(SettingDefinition.string("arenas.commands", "arenas", "msg,tell,w,reply,r,staffchat,report,help", 300, null,
                "Commands players may use during a match, comma separated (/arena always works)."));
        integer(r, "arenas.rewards-per-day", 10, 0, 10_000, "Matches per player per day that give rewards.");
        integer(r, "arenas.reward-min-players", 2, 1, 100, "Players a match needs before the winner gets a reward.");

        module(r, "gameevents", "Game events", "Planned events: tournaments, treasure hunts, goals, bosses, seasons: /gameevent.");
        for (EventType t : EventType.values()) bool(r, t.settingKey(), true, t.label + " events can be planned and start.");
        bool(r, "gameevents.announce", true, "Tells everyone in chat about reminders, starts and results.");
        r.define(SettingDefinition.string("gameevents.reminder-minutes", "gameevents", "30,10,1", 100, null, "Minutes before the start to remind players, comma separated."));
        r.define(SettingDefinition.string("gameevents.timezone", "gameevents", "", 64, null, "Time zone for event times, like Europe/Berlin (empty = the server's)."));
        integer(r, "gameevents.points-first", 10, 0, 100_000, "Season points for first place in an event.");
        integer(r, "gameevents.points-second", 6, 0, 100_000, "Season points for second place in an event.");
        integer(r, "gameevents.points-third", 3, 0, 100_000, "Season points for third place in an event.");
        integer(r, "gameevents.points-others", 1, 0, 100_000, "Season points for everyone else with a place in an event.");
        integer(r, "gameevents.points-arena-win", 1, 0, 100_000, "Season points for winning an arena match (counted up to arenas.rewards-per-day).");

        r.suggests("arenas", "economy");
        r.suggests("gameevents", "arenas", "economy");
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
