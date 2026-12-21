package com.mcserver.discordbot.game.announce;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;

/**
 * The announcements as they are right now: the messages, the interval and the order read from config.yml, and which
 * message went out last. It holds no Bukkit types and no timer; {@code AnnounceRuntime} owns those and asks this
 * class what to send. Nothing here is stored in the database: a restart starts the rotation again.
 */
public final class AnnounceService {

    /** What config.yml said, after clamping and strict parsing. */
    public record Settings(List<Announcement> messages, int intervalSeconds, AnnounceMode mode) { }

    /** The settings now in use and every problem found while reading them (empty when the config was clean). */
    public record Configured(Settings settings, List<String> problems) { }

    private volatile Settings settings = new Settings(List.of(), AnnounceRules.DEFAULT_INTERVAL_SECONDS, AnnounceMode.ORDER);
    private volatile List<String> problems = List.of();
    private int last = -1; // index of the message sent last; guarded by this

    /**
     * Reads the config values. {@code rawMessages} must be the list from {@code FileConfiguration#getList} (null when
     * the key is missing). The rotation starts again from the first message only when the list itself changed, so a
     * reload that touches nothing in the list does not repeat the message that just went out.
     */
    public synchronized Configured configure(List<?> rawMessages, long rawInterval, String modeWord) {
        AnnounceRules.Parsed parsed = AnnounceRules.parse(rawMessages);
        AnnounceRules.ModeRead mode = AnnounceRules.parseMode(modeWord);
        int interval = AnnounceRules.intervalSeconds(rawInterval);
        List<String> all = new ArrayList<>(parsed.problems());
        if (mode.unknown() != null) all.add(AnnounceView.unknownMode(mode.unknown()));
        if (rawInterval != interval) all.add(AnnounceView.intervalOutOfRange(rawInterval, interval));
        if (!parsed.messages().equals(settings.messages())) last = -1;
        settings = new Settings(List.copyOf(parsed.messages()), interval, mode.mode());
        problems = List.copyOf(all);
        return new Configured(settings, problems);
    }

    public Settings settings() {
        return settings;
    }

    public List<String> problems() {
        return problems;
    }

    /**
     * Chooses the message to send now and remembers it as the last one. Null when there is no message or none has an
     * audience, in which case the rotation stays where it was.
     */
    public synchronized Announcement next(IntUnaryOperator random, Predicate<Announcement> hasAudience) {
        Settings s = settings;
        int index = AnnounceRules.pick(s.messages(), last, s.mode(), random, hasAudience);
        if (index < 0) return null;
        last = index;
        return s.messages().get(index);
    }
}
