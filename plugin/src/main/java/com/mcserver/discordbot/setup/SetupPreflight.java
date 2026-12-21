package com.mcserver.discordbot.setup;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * Checks a {@link SetupPlanner.Plan} against what Discord allows and what the bot may do, before anything is
 * made. A blocker means the build would fail part-way, so Build stays off. A warning means the build works but
 * the admin should know something first. Pure: the numbers come in as {@link Facts}.
 */
public final class SetupPreflight {

    /** Discord's documented limits. Not yet checked against a live server. */
    public static final int MAX_ROLES = 250;
    public static final int MAX_CHANNELS = 500;
    public static final int MAX_PER_CATEGORY = 50;

    private SetupPreflight() { }

    /**
     * @param roles          roles in the server now, the public role included
     * @param channels       channels in the server now, categories included
     * @param childrenOf     how many channels the category with this name holds (asked only for categories that exist)
     * @param botPermissions names of the bot's guild permissions, as the {@code Permission} constants
     */
    public record Facts(int roles, int channels, ToIntFunction<String> childrenOf, Set<String> botPermissions) { }

    public record Result(List<String> blockers, List<String> warnings) {
        public boolean ok() {
            return blockers.isEmpty();
        }
    }

    public static Result check(SetupPlanner.Plan plan, Facts facts) {
        List<String> blockers = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        boolean admin = facts.botPermissions().contains("ADMINISTRATOR");

        Map<String, Theme.RoleDef> roleDefs = new HashMap<>();
        for (Theme.RoleDef role : plan.theme().roles()) roleDefs.put(role.key(), role);
        Map<String, Theme.CategoryDef> categoryDefs = new HashMap<>();
        Map<String, Theme.ChannelDef> channelDefs = new HashMap<>();
        for (Theme.CategoryDef category : plan.theme().categories()) {
            categoryDefs.put(category.key(), category);
            for (Theme.ChannelDef channel : category.channels()) channelDefs.put(channel.key(), channel);
        }

        int newRoles = 0;
        int newChannels = 0;
        boolean staffVoiceToMake = false;
        boolean restrictedToMake = false;
        Map<String, Integer> newPerCategory = new HashMap<>();
        for (SetupPlanner.Item item : plan.items()) {
            if (item.exists()) continue;
            switch (item.type()) {
                case ROLE -> newRoles++;
                case CATEGORY -> {
                    newChannels++;
                    Theme.CategoryDef def = categoryDefs.get(item.key());
                    if (def != null && def.access() != Theme.Access.PUBLIC) restrictedToMake = true;
                }
                case TEXT, VOICE -> {
                    newChannels++;
                    newPerCategory.merge(item.parentKey(), 1, Integer::sum);
                    Theme.ChannelDef def = channelDefs.get(item.key());
                    if (def != null && def.access() != Theme.Access.PUBLIC) restrictedToMake = true;
                    if (def != null && def.kind() == Theme.Kind.VOICE && def.access() == Theme.Access.STAFF) staffVoiceToMake = true;
                }
            }
        }

        if (facts.roles() + newRoles > MAX_ROLES) {
            blockers.add("The server has " + facts.roles() + " roles and Discord allows " + MAX_ROLES + "; this layout adds " + newRoles + ".");
        }
        if (facts.channels() + newChannels > MAX_CHANNELS) {
            blockers.add("The server has " + facts.channels() + " channels and categories and Discord allows " + MAX_CHANNELS
                    + "; this layout adds " + newChannels + ".");
        }
        for (SetupPlanner.Item item : plan.items()) {
            if (item.type() != SetupPlanner.Type.CATEGORY) continue;
            int added = newPerCategory.getOrDefault(item.key(), 0);
            if (added == 0) continue;
            int present = item.exists() ? facts.childrenOf().applyAsInt(item.name()) : 0;
            if (present + added > MAX_PER_CATEGORY) {
                blockers.add("Category \"" + item.name() + "\" would hold " + (present + added) + " channels and Discord allows " + MAX_PER_CATEGORY + ".");
            }
        }

        if (staffVoiceToMake && !admin && !facts.botPermissions().contains("VOICE_CONNECT")) {
            blockers.add("I need the Connect permission to set up staff-only voice channels. Give my role Connect, or leave the voice part out.");
        }

        for (SetupPlanner.Item item : plan.items()) {
            if (item.type() != SetupPlanner.Type.ROLE) continue;
            Theme.RoleDef def = roleDefs.get(item.key());
            if (def == null) continue;
            if (!item.exists()) {
                if (admin) continue;
                List<String> cannotGive = new ArrayList<>();
                for (String permission : def.permissions()) {
                    if (!facts.botPermissions().contains(permission)) cannotGive.add(pretty(permission));
                }
                if (!cannotGive.isEmpty()) {
                    warnings.add("Role \"" + item.name() + "\" will be made without " + String.join(", ", cannotGive)
                            + ", because I don't have it myself. Add it by hand.");
                }
            } else if (def.staff() && restrictedToMake) {
                warnings.add("The existing role \"" + item.name() + "\" will count as staff: it gets access to the new staff channels. "
                        + "Check that it is the role you mean.");
            }
        }
        return new Result(List.copyOf(blockers), List.copyOf(warnings));
    }

    /** {@code KICK_MEMBERS} to {@code Kick Members}. */
    static String pretty(String permission) {
        StringBuilder out = new StringBuilder();
        for (String word : permission.toLowerCase(Locale.ROOT).split("_")) {
            if (word.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }
}
