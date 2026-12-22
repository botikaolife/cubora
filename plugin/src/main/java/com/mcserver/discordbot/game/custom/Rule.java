package com.mcserver.discordbot.game.custom;

import org.bukkit.configuration.ConfigurationSection;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;
import java.util.function.Predicate;

/**
 * One automation from {@code custom/automations.yml}.
 *
 * @param cooldown  seconds before it runs again, for the same player when it is about one
 * @param once      runs once per player, ever
 * @param perHour   most runs in an hour; 0 = no limit of its own
 * @param runMissed a scheduled time the server was off for is made up for after the start
 * @param zone      null = the time zone of the module
 */
public record Rule(String id, boolean enabled, Trigger trigger, List<Condition> conditions, List<Step> steps, long cooldown, boolean once, int perHour,
                   int retries, long retryWait, boolean runMissed, ZoneId zone) {

    public static Rule parse(String id, ConfigurationSection s, Predicate<String> isItem) {
        Trigger t = Trigger.parse(s.getString("when"));
        boolean once = s.getBoolean("once", t.kind().once);
        long cooldown = Fields.duration(s, "cooldown", 0);
        if (once && !t.kind().player) throw new IllegalArgumentException("once only works in a rule about a player");
        if (!once && t.kind() == Trigger.Kind.PLAYTIME) throw new IllegalArgumentException("a playtime rule always runs once per player");
        ZoneId zone = null;
        String z = s.getString("timezone", "").strip();
        try {
            if (!z.isEmpty()) zone = ZoneId.of(z);
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("\"" + z + "\" is not a time zone. Example: Europe/Berlin");
        }
        String missed = s.getString("missed", "skip");
        if (!missed.equals("skip") && !missed.equals("run")) throw new IllegalArgumentException("missed can be skip or run");
        return new Rule(id, s.getBoolean("enabled", true), t, Condition.parseAll(Fields.lines(s, "if")), Step.parseAll(Fields.lines(s, "do"), t.scope(), isItem),
                cooldown, once, Fields.number(s, "limit-per-hour", 0, 0, 100_000), Fields.number(s, "retries", 0, 0, 10), Fields.duration(s, "retry-wait", 60),
                missed.equals("run"), zone);
    }
}
