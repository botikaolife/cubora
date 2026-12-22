package com.mcserver.discordbot.game.custom;

import org.bukkit.configuration.ConfigurationSection;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * One command from {@code custom/commands.yml}.
 *
 * @param minArgs words a player must type after it
 * @param discord the answer on Discord; empty when it does not exist there
 */
public record CustomCommand(String id, List<String> aliases, String description, String usage, String permission, int minArgs, long cooldown, boolean once,
                            List<Condition> conditions, List<Step> steps, String discord) {

    static final Trigger.Scope SCOPE = scope();

    private static Trigger.Scope scope() {
        Set<String> names = new HashSet<>(Template.GENERAL);
        names.addAll(Template.PLAYER);
        names.add("args");
        for (int i = 1; i <= 9; i++) names.add("arg" + i);
        return new Trigger.Scope(true, false, names);
    }

    public static CustomCommand parse(String id, ConfigurationSection s, Predicate<String> isItem) {
        List<String> aliases = Fields.lines(s, "aliases");
        for (String a : aliases) if (!CustomFile.isId(a)) throw new IllegalArgumentException("\"" + a + "\" can't be an alias: use small letters, numbers, - and _");
        List<Step> steps = Step.parseAll(Fields.lines(s, "do"), SCOPE, isItem);
        String discord = s.getString("discord", "").strip();
        if (discord.length() > 1800) throw new IllegalArgumentException("the Discord answer can be at most 1800 characters long");
        for (String name : Template.names(discord)) if (!Template.GENERAL.contains(name)) throw new IllegalArgumentException("{" + name + "} does not work in a Discord answer");
        if (steps.isEmpty() && discord.isEmpty()) throw new IllegalArgumentException("it does nothing: add a line under \"do\" or a \"discord\" answer");
        return new CustomCommand(id, aliases, s.getString("description", "").strip(), s.getString("usage", "").strip(), s.getString("permission", "").strip(),
                Fields.number(s, "args", 0, 0, 9), Fields.duration(s, "cooldown", 0), s.getBoolean("once", false), Condition.parseAll(Fields.lines(s, "if")), steps, discord);
    }
}
