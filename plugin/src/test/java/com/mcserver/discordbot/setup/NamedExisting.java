package com.mcserver.discordbot.setup;

/** Test helper: a server where things are found by name only and keep their names. */
abstract class NamedExisting implements SetupPlanner.Existing {

    abstract boolean role(String name);

    abstract boolean category(String name);

    abstract boolean channel(Theme.Kind kind, String name);

    @Override
    public SetupPlanner.Match find(SetupPlanner.Type type, String key, String name) {
        boolean there = switch (type) {
            case ROLE -> role(name);
            case CATEGORY -> category(name);
            case TEXT -> channel(Theme.Kind.TEXT, name);
            case VOICE -> channel(Theme.Kind.VOICE, name);
        };
        return there ? new SetupPlanner.Match("id-" + key, name, false) : null;
    }
}
