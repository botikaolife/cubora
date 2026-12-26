package com.mcserver.discordbot.settings;

import java.util.List;

/**
 * The mode modules: the mechanics that make a server Lifesteal, Hardcore, Creative, Skyblock, Prison,
 * Factions or Roleplay, plus per-world rules. All ship switched off; a profile (or {@code /settings}) turns them on.
 */
public final class ModeModules {

    /** Ids in registration order. */
    public static final List<String> IDS = List.of("worldrules", "hearts", "hardcore", "plots", "islands", "mines", "factions", "roleplay");

    private ModeModules() { }

    static void register(ModuleRegistry r) {
        module(r, "worldrules", "World rules", "PvP, keep-inventory, hunger, explosion, monster and money rules per world.");
        for (String[] rule : new String[][] {
                {"pvp-off-worlds", "Worlds without PvP"}, {"keep-inventory-worlds", "Worlds where players keep items and XP on death"},
                {"no-hunger-worlds", "Worlds without hunger"}, {"no-fall-damage-worlds", "Worlds without fall damage"},
                {"no-explosion-worlds", "Worlds where explosions break nothing"}, {"no-monster-worlds", "Worlds where monsters do not spawn on their own"},
                {"money-off-worlds", "Worlds where money, trading and shop commands are refused"}}) {
            r.define(SettingDefinition.string("worldrules." + rule[0], "worldrules", "", 200, null, rule[1] + ", comma separated; * = all."));
        }

        module(r, "hearts", "Lifesteal hearts", "Kill a player to take a heart; run out and you are eliminated: /hearts.");
        integer(r, "hearts.start", 10, 1, 50, "Hearts a new player starts with.");
        integer(r, "hearts.max", 20, 1, 100, "Most hearts a player can have.");
        integer(r, "hearts.steal", 1, 1, 20, "Hearts taken by a kill.");
        integer(r, "hearts.repeat-minutes", 10, 0, 10080, "Minutes before killing the same player takes hearts again.");
        bool(r, "hearts.same-address", false, "Kills between players on the same internet address count.");
        bool(r, "hearts.natural-loss", false, "Dying without a killer also costs a heart.");
        integer(r, "hearts.combat-seconds", 15, 0, 300, "Seconds a fight lasts after the last hit (0 = no combat tag).");
        bool(r, "hearts.combat-log", true, "Disconnecting during a fight counts as being killed.");
        bool(r, "hearts.zero-spectate", true, "Players with no hearts become spectators.");
        bool(r, "hearts.zero-ban", false, "Players with no hearts cannot join until revived.");
        bool(r, "hearts.withdraw", true, "/hearts withdraw turns a heart into an item others can use.");
        bool(r, "hearts.revive", true, "Players can revive an eliminated player by giving up hearts.");
        integer(r, "hearts.revive-cost", 2, 1, 50, "Hearts it costs to revive someone.");
        integer(r, "hearts.revive-hearts", 3, 1, 50, "Hearts a revived player returns with.");
        bool(r, "hearts.announce", true, "Announces eliminations and revivals.");
        r.define(SettingDefinition.string("hearts.season", "hearts", "1", 32, null, "Season name; a new name starts everyone fresh (old seasons are kept)."));

        module(r, "hardcore", "Hardcore lives", "Players have a few lives; the last death eliminates them: /lives.");
        integer(r, "hardcore.lives", 3, 1, 100, "Lives a player starts with, and the most they can have.");
        bool(r, "hardcore.pvp-only", false, "Only deaths caused by a player cost a life.");
        integer(r, "hardcore.regen-hours", 0, 0, 8760, "Hours until a lost life comes back (0 = never).");
        bool(r, "hardcore.give", true, "/lives give passes one of your lives on, also to bring someone back.");
        bool(r, "hardcore.zero-spectate", true, "Players without lives become spectators.");
        bool(r, "hardcore.zero-ban", false, "Players without lives cannot join until someone brings them back.");
        bool(r, "hardcore.announce", true, "Announces eliminations and returns.");
        r.define(SettingDefinition.string("hardcore.season", "hardcore", "1", 32, null, "Season name; a new name starts everyone fresh (old seasons are kept)."));
        r.apartByWorlds("hearts", "hardcore");

        module(r, "plots", "Creative plots", "A plot world where players claim, share and reset building plots: /plot.");
        integer(r, "plots.size", 64, 16, 200, "How long a side of a plot is, in blocks. For a plot world that is there already it counts after starting that world over, which works while nobody has a plot.");
        integer(r, "plots.road", 5, 3, 15, "How wide the roads between plots are, in blocks. Like the size, it counts for a new plot world.");
        integer(r, "plots.max", 2, 1, 100, "Plots one player may own.");
        bool(r, "plots.creative", true, "Creative mode in the plot world; survival items are kept aside and returned.");
        bool(r, "plots.always-day", true, "The sun stays up in the plot world. With the worlds feature it is a rule of that world instead.");
        bool(r, "plots.explosions", false, "TNT and other explosions work in the plot world in creative mode. With the worlds feature it is a rule of that world instead.");
        bool(r, "plots.visitors-use", false, "Visitors may use doors, buttons and containers on plots.");

        module(r, "islands", "Skyblock islands", "A void world where every team starts on its own island: /island.");
        integer(r, "islands.size", 100, 32, 400, "Side of the protected area a new island gets, in blocks.");
        integer(r, "islands.max-size", 200, 32, 400, "Largest side an island can be upgraded to.");
        integer(r, "islands.upgrade-step", 20, 2, 100, "Blocks one upgrade adds.");
        integer(r, "islands.upgrade-cost", 1000, 0, 1_000_000_000L, "Money for the first upgrade; each next one costs this much more.");
        bool(r, "islands.together", false, "New players join the first island instead of starting their own.");
        integer(r, "islands.max-members", 4, 1, 50, "Players on one island, with its owner.");
        integer(r, "islands.recreate-hours", 24, 0, 8760, "Hours after deleting an island before its owner can start another.");
        bool(r, "islands.void-rescue", true, "Falling into the void on an island world returns you home instead of killing you.");
        bool(r, "islands.visitors", true, "A new island is open to visitors. Its owner can change that with /island lock.");
        bool(r, "islands.visitors-use", false, "Visitors may use doors, buttons and containers on islands.");
        bool(r, "islands.ores", false, "A cobblestone generator now and then gives ore.");
        bool(r, "islands.helper", true, "/skillissue gives a lava bucket, ice and a sapling to who lost theirs.");
        integer(r, "islands.helper-minutes", 60, 1, 10080, "Minutes until the same player or island can get that help again.");
        bool(r, "islands.pvp", false, "Players can hurt each other on the island world.");

        module(r, "mines", "Prison mines", "Mines that refill, a rank ladder and prestige: /mine, /rankup and /prestige.");
        integer(r, "mines.max-blocks", 200_000, 1000, 2_000_000, "Largest mine, in blocks.");
        integer(r, "mines.refill-percent", 60, 0, 100, "A mine refills when this much of it is mined (0 = timer only).");
        bool(r, "mines.announce", true, "Tells players near a mine when it refills.");
        bool(r, "mines.prestige", true, "Players on the last rank can prestige and start the ladder again.");
        integer(r, "mines.prestige-max", 10, 1, 1000, "Highest prestige.");
        integer(r, "mines.prestige-cost-percent", 50, 0, 1000, "Each prestige makes rank-ups this much more expensive.");

        module(r, "factions", "Factions", "Factions with land, power, allies, enemies and optional raids: /faction.");
        integer(r, "factions.create-cost", 0, 0, 1_000_000_000L, "Money it costs to start a faction (needs the economy module).");
        integer(r, "factions.max-members", 20, 1, 500, "Players in one faction.");
        integer(r, "factions.max-power", 10, 1, 1000, "Power one player can have. A faction can hold one chunk per power.");
        integer(r, "factions.death-power", 2, 0, 1000, "Power lost by dying.");
        integer(r, "factions.power-minutes", 60, 1, 10080, "Minutes to regain one power.");
        r.define(SettingDefinition.string("factions.blocked-worlds", "factions", "", 200, null, "Worlds where factions cannot claim land, comma separated."));
        bool(r, "factions.friendly-fire", false, "Members and allies can hurt each other.");
        bool(r, "factions.block-explosions", true, "Explosions do not break faction land.");
        bool(r, "factions.raids", false, "Enemies can take land from a faction that holds more land than its power.");
        r.apartByWorlds("claims", "factions");

        module(r, "roleplay", "Roleplay", "Characters, in-character local chat, emotes and dice: /character.");
        integer(r, "roleplay.max-characters", 3, 1, 20, "Characters one player may have.");
        bool(r, "roleplay.chat", true, "Normal chat is spoken by your character and only heard nearby; /ooc reaches everyone.");
        integer(r, "roleplay.local-radius", 30, 1, 1000, "Blocks in-character chat, emotes and dice reach.");
        bool(r, "roleplay.emotes", true, "/emote describes what your character does.");
        bool(r, "roleplay.dice", true, "/roll rolls dice everyone nearby sees.");

        for (String id : List.of("islands", "mines", "factions")) r.suggests(id, "economy");
        r.suggests("mines", "shop");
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
