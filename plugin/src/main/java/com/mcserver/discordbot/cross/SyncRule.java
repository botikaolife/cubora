package com.mcserver.discordbot.cross;

import java.util.List;
import java.util.Locale;

/**
 * The pure rules of rank sync. Each mapping remembers what both sides looked like last time, so a change can be told
 * from an echo of our own change: after we copy a change over, the next look finds both sides equal to the remembered
 * result and does nothing. That is what stops the two sides from chasing each other.
 */
public final class SyncRule {

    public enum Direction { TO_DISCORD, TO_MINECRAFT, BOTH }

    /** What was seen last time ({@code mc}, {@code dc}) and what was decided ({@code member}). */
    public record State(boolean mc, boolean dc, boolean member) { }

    /** What each side should look like now. */
    public record Decision(boolean minecraft, boolean discord, boolean member) { }

    private SyncRule() { }

    /**
     * @param prev       null the first time this player is seen for this mapping
     * @param mc         has it in Minecraft, without counting what the sync itself granted
     * @param dc         has the Discord role
     * @param mcWritable true for teams, which the sync can really take away; false for ranks, which come from a
     *                   permissions plugin: the sync can add one but never take away what that plugin gives
     */
    public static Decision decide(Direction direction, State prev, boolean mc, boolean dc, boolean mcWritable) {
        switch (direction) {
            case TO_DISCORD:
                return new Decision(mc, mc, mc);
            case TO_MINECRAFT:
                return new Decision(mcWritable ? dc : dc || mc, dc, dc);
            default:
                boolean member;
                if (prev == null) member = mc || dc;               // first look: nobody loses anything
                else if (mc != prev.mc()) member = mc;             // changed in Minecraft (it wins when both changed)
                else if (dc != prev.dc()) member = dc;             // changed on Discord
                else member = prev.member();                       // nothing new; finish an earlier change if needed
                if (!member && mc && !mcWritable) member = true;   // a permissions plugin still gives the rank
                return new Decision(member, member, member);
        }
    }

    /**
     * Why a role may not give this permission, or null when it may. {@code allowList} is comma separated; an entry
     * ending in a dot allows everything below it. Wildcards, bypass and administration permissions are never allowed.
     */
    public static String permissionProblem(String node, String allowList) {
        if (node == null || !node.matches("[a-z0-9_-]+(\\.[a-z0-9_-]+)+")) return "That isn't a plain permission name (no wildcards).";
        if (node.contains("bypass") || node.contains(".admin") || node.startsWith("minecord.settings") || node.startsWith("minecord.setup")
                || node.startsWith("minecord.staff") || node.startsWith("minecord.mod.") || node.startsWith("minecord.rank.")) {
            return "Administration, staff, bypass and rank permissions can't come from a role (map ranks with /ranksync add).";
        }
        for (String raw : List.of(allowList.split(","))) {
            String entry = raw.trim().toLowerCase(Locale.ROOT);
            if (entry.isEmpty()) continue;
            if (entry.endsWith(".") ? node.startsWith(entry) : node.equals(entry)) return null;
        }
        return "That permission isn't on the allow list (`/settings set ranksync.permission-allow ...` in Minecraft).";
    }
}
