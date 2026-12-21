package com.mcserver.discordbot.modcmd;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Which channels <b>Minecord</b> locked. {@code !unlock} and {@code !unlockdown} used to clear the
 * "send messages" override of @everyone in every channel they touched, which also opened channels that
 * were read-only by design (rules, announcements, anything the /setup builder made read-only). Now only a
 * channel that this bot locked is unlocked again.
 */
public final class LockState {
    public static final String KEY = "moderation.locked-channels";
    public static final int MAX = 500;
    private static final Pattern ID = Pattern.compile("\\d{15,20}");

    public enum Lock { LOCK, ALREADY_LOCKED, READ_ONLY }
    public enum Unlock { UNLOCK, NOT_LOCKED, NOT_MINE }

    private LockState() { }

    /** @param denied @everyone already has "send messages" denied here; @param mine this bot locked it */
    public static Lock lock(boolean denied, boolean mine) {
        if (!denied) return Lock.LOCK;
        return mine ? Lock.ALREADY_LOCKED : Lock.READ_ONLY;
    }

    public static Unlock unlock(boolean denied, boolean mine) {
        if (!mine) return Unlock.NOT_MINE;
        return denied ? Unlock.UNLOCK : Unlock.NOT_LOCKED;
    }

    /** Strict: anything that is not a plain id is dropped, repeats are dropped, at most {@link #MAX}. */
    public static List<String> decode(String stored) {
        Set<String> out = new LinkedHashSet<>();
        if (stored != null) {
            for (String part : stored.split(",")) {
                String id = part.trim();
                if (ID.matcher(id).matches() && out.size() < MAX) out.add(id);
            }
        }
        return new ArrayList<>(out);
    }

    public static String encode(Collection<String> ids) {
        return String.join(",", new LinkedHashSet<>(ids).stream().filter(s -> ID.matcher(s).matches()).limit(MAX).toList());
    }

    public static String add(String stored, Collection<String> ids) {
        Set<String> all = new LinkedHashSet<>(decode(stored));
        all.addAll(ids);
        return encode(all);
    }

    public static String remove(String stored, Collection<String> ids) {
        List<String> all = new ArrayList<>(decode(stored));
        all.removeAll(ids);
        return encode(all);
    }
}
