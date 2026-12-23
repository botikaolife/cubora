package com.mcserver.discordbot.settings;

import java.util.List;

/** The MAJOR-VII modules: automations, custom commands, menus and reward bundles. Each works without the others. All ship switched off. */
public final class CustomModules {

    /** Ids in registration order. */
    public static final List<String> IDS = List.of("bundles", "menus", "automation", "customcommands");
    private static final String CONSOLE = "Steps may run console commands. Leave it off unless you need it.";

    private CustomModules() { }

    static void register(ModuleRegistry r) {
        module(r, "bundles", "Reward bundles", "Named sets of rewards for rules, commands and menus: /bundle.");

        module(r, "menus", "Custom menus", "Your own click menus, without code: /menu.");
        bool(r, "menus.console", false, CONSOLE);

        module(r, "automation", "Automation", "When this happens, do that; also at set times: /automation.");
        bool(r, "automation.schedules", true, "Rules can run at set times.");
        bool(r, "automation.console", false, CONSOLE);
        r.define(SettingDefinition.string("automation.console-blocked", "automation",
                "op,deop,stop,restart,reload,rl,execute,function,return,schedule,datapack,settings,setup,profiles,minecord,automation,customcommand,menu,bundle", 500, null,
                "Console commands that rules, custom commands and menus may never run, comma separated."));
        r.define(SettingDefinition.string("automation.timezone", "automation", "", 64, null, "Time zone for times in rules, commands and menus, like Europe/Berlin (empty = the server's)."));
        integer(r, "automation.runs-per-minute", 120, 1, 10_000, "Most times one rule may run in a minute; more is held back.");
        integer(r, "automation.pause-after-failures", 5, 0, 1000, "Pauses a rule that failed this many times in a row (0 = never).");
        bool(r, "automation.notify-failures", true, "Tells online staff and the Discord alert channel when a rule fails.");
        integer(r, "automation.history-days", 30, 1, 3650, "Days the history of runs is kept.");

        module(r, "customcommands", "Custom commands", "Your own commands and short names, without code: /customcommand.");
        bool(r, "customcommands.console", false, CONSOLE);

        r.suggests("menus", "bundles", "customcommands");
        r.suggests("automation", "bundles", "economy");
        r.suggests("customcommands", "bundles", "menus");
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
