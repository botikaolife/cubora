package com.mcserver.discordbot.settings;

import java.util.List;

/** Permission groups, chest shops, worlds, the hub, twists, Manhunt, hide among the sheep, trolls, own sounds, password login, skins and old combat: modules on top of the others. All but skins ship switched off. */
public final class ExtraModules {

    /** Ids in registration order. */
    public static final List<String> IDS = List.of("groups", "chestshops", "worlds", "hub", "twists", "manhunt", "oneblock", "sheep", "troll", "sounds", "login", "skins", "oldcombat", "mainrules", "unlocks");

    private ExtraModules() { }

    static void register(ModuleRegistry r) {
        module(r, "groups", "Permission groups", "Groups with permissions, also for a limited time: /group. Not needed with LuckPerms.");
        integer(r, "groups.notice-days", 3, 0, 365, "Players hear at joining that a group ends within this many days (0 = on the last day only).");
        r.define(SettingDefinition.string("groups.owner", "groups", "", 20, null, "The player who runs the server. They get the Owner rank, shown before their name. Empty = nobody."));

        module(r, "chestshops", "Chest shops", "Players sell and buy items from a chest with a sign: /chestshop.");
        integer(r, "chestshops.max-per-player", 10, 1, 10_000, "Shops one player may have.");
        integer(r, "chestshops.tax-percent", 0, 0, 90, "Percent of a sale that the shop owner does not get.");
        integer(r, "chestshops.create-cost", 0, 0, 1_000_000_000L, "Money it costs to make a shop.");
        bool(r, "chestshops.notify", true, "Owners hear about sales at once, and at joining what was sold while they were away.");
        bool(r, "chestshops.find", true, "/chestshop find shows everyone where an item is sold or bought.");
        integer(r, "chestshops.log-days", 90, 1, 3650, "Days the list of sales is kept.");
        r.requires("chestshops", "economy");

        module(r, "worlds", "Worlds", "Several worlds on one server, each with its own features, rules and items: /worlds.");
        bool(r, "worlds.lobby", true, "The first extra world also switches on the hub and builds it.");
        bool(r, "worlds.separate-items", true, "Every world has its own items, ender chest, XP and health. Creative worlds always do.");
        bool(r, "worlds.show-mode", true, "The player list shows who is in which world, and a title says where you arrive.");

        bool(r, "worlds.tab-own-world", false, "The player list shows only who is in the same world. Off: everyone on the server.");

        module(r, "hub", "Hub", "A lobby world with figures for the game modes and an endless parkour: /hub.");
        bool(r, "hub.on-join", true, "Players arrive at the hub when they join. The hub remembers where they were.");
        bool(r, "hub.auto-npcs", true, "Game modes that are switched on get a figure in the ready-made hub by themselves.");
        bool(r, "hub.always-day", true, "The sun stays up in the hub.");
        bool(r, "hub.protect", true, "Nobody can change the ready-made hub, except staff in creative mode or with /hub edit.");
        bool(r, "hub.compass", true, "Players in the hub have a compass that opens the list of game modes, and a feather that starts the parkour.");
        bool(r, "hub.double-jump", true, "In the hub, pressing jump twice throws you forward.");
        integer(r, "hub.speed", 2, 0, 3, "How fast players run in the hub (0 = as usual). It ends when they leave.");
        bool(r, "hub.launch-pads", true, "An iron plate on an emerald block throws players far through the air. The ready-made hub has four.");
        bool(r, "hub.parkour", true, "The endless parkour, where new blocks appear as you jump.");
        bool(r, "hub.parkour-announce", true, "Everyone at the hub hears about a new parkour record.");
        r.define(SettingDefinition.string("hub.welcome", "hub", "&b&lWelcome!", 100, null, "The floating text in front of arriving players, with & colours."));
        r.suggests("worlds", "hub");

        module(r, "twists", "Challenges", "Something is different in a world: drops x100, tiny players, a floor of lava and more: /challenge.");
        bool(r, "twists.pick-on-join", true, "Whoever comes into an empty Challenges world is asked what to play.");
        integer(r, "twists.random-minutes", 20, 0, 1440, "With random challenges, minutes until the next one is drawn (0 = only with /challenge roll).");
        integer(r, "twists.tiny-times", 10, 2, 16, "How many times smaller tiny players are.");
        integer(r, "twists.giant-times", 10, 2, 16, "How many times bigger giant players are.");
        integer(r, "twists.swap-minutes", 5, 1, 60, "Minutes until players swap places in Death Swap.");
        integer(r, "twists.swap-countdown", 10, 3, 60, "Seconds a challenge counts down after somebody started it.");
        bool(r, "twists.swap-anyone", true, "Every player may choose, start and stop challenges. Off: only staff.");
        integer(r, "twists.lava-seconds", 6, 1, 60, "Seconds the rising lava takes for each block.");
        integer(r, "twists.drops-times", 100, 2, 1000, "How many times as much blocks and creatures drop with Drops x100.");
        r.requires("twists", "worlds");

        module(r, "manhunt", "Manhunt", "Runners try to kill the dragon while hunters chase them with a compass: /manhunt.");
        integer(r, "manhunt.head-start", 30, 0, 600, "Seconds the hunters have to stand still at the start.");
        integer(r, "manhunt.rejoin-minutes", 5, 0, 60, "Minutes a runner who lost the connection has to come back.");
        integer(r, "manhunt.minutes", 0, 0, 600, "Minutes the runners have to stay alive to win, also without the dragon (0 = no limit).");
        bool(r, "manhunt.compass", true, "Hunters get a compass that points at the nearest runner.");
        bool(r, "manhunt.announce", true, "Everyone hears when somebody wants to play.");
        bool(r, "manhunt.keep-maps", false, "Keeps the map of a round on the disk when the next one gets a new map. Otherwise it is deleted.");
        r.requires("manhunt", "worlds");

        module(r, "oneblock", "One Block", "A single block in the sky that comes back when you break it: one for all, or one for each player.");
        bool(r, "oneblock.together", true, "One island together: everyone plays on the same block. Off: every player gets a block and an island of their own.");
        bool(r, "oneblock.void-rescue", true, "Who falls into the void is put back on the block with everything they carry, instead of dying.");
        bool(r, "oneblock.chests", true, "Now and then the block is a chest with useful things.");
        bool(r, "oneblock.creatures", true, "Now and then an animal or a monster appears on the block.");
        integer(r, "oneblock.phase-percent", 100, 10, 1000, "How long every phase takes, in percent (50 = twice as fast, 200 = twice as long).");
        r.requires("oneblock", "worlds");

        module(r, "sheep", "Hide among the sheep", "Players look like sheep in a flock and a seeker has to find them: /sheep.");
        integer(r, "sheep.flock", 30, 5, 100, "Real sheep that graze around the hidden players.");
        integer(r, "sheep.radius", 14, 6, 48, "How far from the start the flock stays, in blocks.");
        integer(r, "sheep.minutes", 4, 1, 30, "How long the sheep have to stay hidden.");
        integer(r, "sheep.head-start", 15, 0, 120, "Seconds the seeker is blind at the start.");
        integer(r, "sheep.guesses", 5, 1, 50, "Real sheep a seeker may hit before they are out.");

        module(r, "troll", "Troll commands", "Harmless pranks for staff: scary sounds, songs, fake lag, chicken rain and more: /troll.");
        bool(r, "troll.sound", true, "A scary sound behind somebody's back.");
        bool(r, "troll.song", true, "A short tune only they hear.");
        bool(r, "troll.lag", true, "Fake lag: now and then they are put back where they just were.");
        bool(r, "troll.boom", true, "An explosion that only they see and hear. Nothing is damaged.");
        bool(r, "troll.ban", true, "A fake ban message, followed by \"just kidding\".");
        bool(r, "troll.spin", true, "Their view spins round for a moment.");
        bool(r, "troll.chickens", true, "Baby chickens rain on them and vanish again.");
        bool(r, "troll.vanish", true, "Their things disappear for a few seconds and come back. Nothing is lost.");
        integer(r, "troll.vanish-seconds", 5, 1, 30, "How long their things are gone.");
        integer(r, "troll.lag-seconds", 10, 2, 60, "How long fake lag lasts.");
        integer(r, "troll.cooldown-seconds", 10, 0, 3600, "Seconds before the same player can be pranked again.");

        module(r, "sounds", "Own sounds", "Players hear sounds you recorded in the launcher, such as your own oink: /sounds.");
        bool(r, "sounds.required", false, "Players who do not want the sounds can not play here.");
        r.define(SettingDefinition.string("sounds.address", "sounds", "", 300, null, "Web address of the sound pack. Only needed behind a proxy such as Velocity."));

        module(r, "login", "Password login", "With online mode off: /register <password> the first time, then /login <password>.");
        integer(r, "login.seconds", 120, 20, 900, "Seconds to log in after joining.");
        integer(r, "login.min-length", 6, 4, 32, "Shortest password.");
        integer(r, "login.tries", 5, 2, 20, "Wrong passwords before the name has to wait, each time longer.");
        bool(r, "login.code-for-known", false, "Who played here before needs a code from the owner for a first password.");

        r.register(new ModuleDefinition("skins", "Skins", "With online mode off, players get the skin of the Minecraft account with their name.", ModuleSide.MINECRAFT, true, "gameplay.skins.enabled"));

        module(r, "oldcombat", "Old combat", "Fighting as in Minecraft 1.8: weapons are ready at once, so fast clicking counts.");
        bool(r, "oldcombat.sweeping", false, "Swords also hurt everyone beside the target, as in newer versions.");
        bool(r, "oldcombat.damage", true, "Swords and axes hit as hard as in 1.8. Off: today's damage, which makes axes very strong.");

        r.register(new ModuleDefinition("mainrules", "Keep inventory, Nether and End", "What you keep when you die, and whether the Nether and the End are open.", ModuleSide.MINECRAFT, true,
                "gameplay.mainrules.enabled"));
        bool(r, "mainrules.keep-inventory", false, "Keep inventory: players keep their items and XP when they die. Counts for every world but Manhunt; also /keepinventory.");
        bool(r, "mainrules.nether", true, "The Nether is open. Off: nobody gets in, and who is there is brought out; also /nether.");
        bool(r, "mainrules.end", true, "The End is open. Off: nobody gets in, and who is there is brought out; also /end.");

        module(r, "unlocks", "Gear unlocks by day", "Better gear unlocks day by day, so nobody races ahead: /unlocks.");
        for (com.mcserver.discordbot.game.unlock.Unlocks.Stage s : com.mcserver.discordbot.game.unlock.Unlocks.Stage.values()) {
            integer(r, s.key(), s.usual, 0, 365, s.label + ": the day it unlocks (1 = from the start, 0 = never).");
        }
        bool(r, "unlocks.minecraft-days", false, "Count days of Minecraft (20 minutes each, only while the server runs) instead of real days.");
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
