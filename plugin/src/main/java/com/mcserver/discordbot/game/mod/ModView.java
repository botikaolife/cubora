package com.mcserver.discordbot.game.mod;

import com.mcserver.discordbot.game.util.Durations;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The text of mutes, warnings and history as plain lines (no colour codes, no Bukkit types) so it is unit tested.
 * Numbers come from {@link PunishRules}, the same rules the listeners use, so what is said is what is enforced.
 */
public final class ModView {

    /** Rows of history shown before "... and N more". */
    public static final int HISTORY_ROWS = 10;

    private ModView() { }

    /** What a muted player is told when they chat. */
    public static String muteNotice(Punishment mute, long now) {
        long left = PunishRules.remaining(mute, now);
        String span = left == PunishRules.PERMANENT ? "permanently" : "for another " + Durations.format(left);
        return "You are muted " + span + ". Reason: " + mute.reason();
    }

    /** What a player is told when they are warned; {@code activeCount} includes this warning. */
    public static String warnNotice(Punishment warn, int activeCount) {
        return "You were warned by " + warn.actorName() + ": " + warn.reason()
                + " (" + activeCount + (activeCount == 1 ? " warning" : " warnings") + " on record)";
    }

    /** What a player is told when they join: their mute, then how many warnings are on record. Empty when clean. */
    public static List<String> joinNotice(java.util.Optional<Punishment> mute, int activeWarnings, long now) {
        List<String> lines = new ArrayList<>();
        mute.ifPresent(m -> lines.add(muteNotice(m, now)));
        if (activeWarnings > 0) {
            lines.add("You have " + activeWarnings + (activeWarnings == 1 ? " warning" : " warnings") + " on record.");
        }
        return lines;
    }

    /** The line staff see when a punishment is issued. */
    public static String staffLine(Punishment p, long now) {
        String base = p.actorName() + (p.kind() == PunishKind.MUTE ? " muted " : " warned ") + p.targetName();
        if (p.kind() == PunishKind.MUTE) {
            long left = PunishRules.remaining(p, now);
            base += left == PunishRules.PERMANENT ? " permanently" : " for " + Durations.format(left);
        }
        return base + ": " + p.reason();
    }

    /** The line staff and the console see when a punishment is lifted by its number. */
    public static String revokeLine(Punishment lifted, String by) {
        return by + " revoked " + lifted.kind().label() + " #" + lifted.id() + " of " + lifted.targetName();
    }

    /**
     * What the player is told when one of their punishments is revoked. {@code activeWarnings} is what is left after
     * the revoke. A mute notice does not promise they can chat: another mute may still be in force.
     */
    public static String revokeNotice(Punishment lifted, int activeWarnings) {
        if (lifted.kind() == PunishKind.MUTE) return "A mute on your record was revoked.";
        return "A warning on your record was revoked (" + activeWarnings
                + (activeWarnings == 1 ? " warning" : " warnings") + " left).";
    }

    /** Said when {@code /punishments revoke} finds nothing to lift. */
    public static String nothingToRevoke(long id) {
        return "No punishment #" + id + " to revoke (it does not exist or was already revoked).";
    }

    /** What a player is told when staff freeze them. */
    public static String freezeNotice(String by) {
        return "You were frozen by " + by + ". Stay where you are and do not log out: a staff member will talk to you.";
    }

    /** What a player is told when a freeze ends. */
    public static String unfreezeNotice() {
        return "You are no longer frozen.";
    }

    /** The line staff and the console see when someone is frozen. */
    public static String freezeLine(String by, String target) {
        return by + " froze " + target;
    }

    /** The line staff and the console see when a freeze ends. */
    public static String unfreezeLine(String by, String target) {
        return by + " unfroze " + target;
    }

    /** "just now", "5m ago", "3d 4h ago". */
    public static String ago(long now, long then) {
        long seconds = Math.max(0, now - then);
        return seconds < 60 ? "just now" : Durations.format(seconds) + " ago";
    }

    /** One history row. */
    public static String row(Punishment p, long now) {
        String state;
        if (p.revoked()) state = "revoked by " + p.revokedBy();
        else if (!p.active(now)) state = "ended";
        else if (p.kind() == PunishKind.WARN) state = "active";
        else {
            long left = PunishRules.remaining(p, now);
            state = left == PunishRules.PERMANENT ? "permanent" : Durations.format(left) + " left";
        }
        return "#" + p.id() + " " + p.kind().label() + " " + ago(now, p.createdAt()) + " by " + p.actorName()
                + ": " + p.reason() + " [" + state + "]";
    }

    /** Header and up to {@link #HISTORY_ROWS} newest rows for {@code /punishments <player>}. */
    public static List<String> history(String playerName, List<Punishment> all, long now) {
        if (all.isEmpty()) return List.of(playerName + " has no punishments.");
        long mutes = all.stream().filter(p -> p.kind() == PunishKind.MUTE && p.active(now)).count();
        int warns = PunishRules.activeWarnings(all, now);
        List<String> lines = new ArrayList<>();
        lines.add(playerName + ": " + mutes + (mutes == 1 ? " active mute, " : " active mutes, ")
                + warns + (warns == 1 ? " active warning, " : " active warnings, ") + all.size() + " on record");
        List<Punishment> newest = all.stream()
                .sorted(Comparator.comparingLong(Punishment::createdAt).thenComparingLong(Punishment::id).reversed())
                .toList();
        for (int i = 0; i < Math.min(HISTORY_ROWS, newest.size()); i++) lines.add(row(newest.get(i), now));
        if (newest.size() > HISTORY_ROWS) lines.add("... and " + (newest.size() - HISTORY_ROWS) + " more");
        return lines;
    }
}
