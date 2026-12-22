package com.mcserver.discordbot.game.ops;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** Which permissions make someone staff, and which actions of staff need a second look. Pure. */
final class StaffPowers {

    static final String OP = "op";
    private static final String PREFIX = "minecord.";
    /** Permissions that are off for normal players but only make playing nicer. */
    private static final List<String> PERKS = List.of(".bypass-", ".unlimited", ".free", "chat.colour", "chatfilter.bypass", "social.nick.colour", "backpack.large", ".exempt",
            "teleport.unsafe", "social.msg.bypass", "protection.bypass");
    private static final List<String> PERK_NODES = List.of("minecord.*", "minecord.kit.*", "minecord.social.nick");

    private StaffPowers() { }

    static boolean counts(String node) {
        return node.startsWith(PREFIX) && !PERK_NODES.contains(node) && PERKS.stream().noneMatch(node::contains);
    }

    /** "op", the permissions someone has, or nothing. */
    static String of(boolean op, Collection<String> nodes, Predicate<String> has) {
        if (op) return OP;
        List<String> held = new ArrayList<>();
        for (String n : nodes) if (has.test(n)) held.add(n.substring(PREFIX.length()));
        held.sort(null);
        return String.join(", ", held);
    }

    static String shorten(String powers) {
        String[] all = powers.split(", ");
        return all.length <= 4 ? powers : all[0] + ", " + all[1] + ", " + all[2] + " and " + (all.length - 3) + " more";
    }

    /** Whether an action from the audit trail is in the owner's list. */
    static boolean sensitive(String action, String list) {
        String a = action.toLowerCase(Locale.ROOT);
        for (String raw : list.split(",")) {
            String s = raw.strip().toLowerCase(Locale.ROOT);
            if (s.endsWith("*") ? a.startsWith(s.substring(0, s.length() - 1)) : a.equals(s)) return true;
        }
        return false;
    }
}
