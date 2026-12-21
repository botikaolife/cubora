package com.mcserver.discordbot.setup;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Creates the roles, categories and channels of a {@link SetupPlanner.Plan} in a real server.
 *
 * Additive: existing things with the same name are reused untouched. Blocking calls ({@code complete()}),
 * so run it on a worker thread, never on a JDA event thread. JDA's rate limiter spaces the requests, and
 * one failing step never stops the rest, except where {@link BuildControl} says the build must stop (time
 * spent, three failed requests in a row) or a Discord limit is reached for that kind of item. Every item is
 * listed in the {@link Result}: created, reused, failed, or skipped (never tried, with the reason).
 * The bot is never given Administrator and never needs it.
 */
public final class ServerBuilder {

    /** What the bot must have in the server before a build starts. */
    public static final List<Permission> REQUIRED = List.of(
            Permission.MANAGE_ROLES, Permission.MANAGE_CHANNEL, Permission.VIEW_CHANNEL,
            Permission.MESSAGE_SEND, Permission.MESSAGE_EMBED_LINKS, Permission.MESSAGE_HISTORY);

    /** @param skipped items the build never tried, each with the reason; not failures of the item itself */
    public record Result(List<String> created, List<String> reused, List<String> failed, List<String> skipped,
                         Map<String, String> ids) {
        /** True if everything asked for was created or already there. */
        public boolean clean() {
            return failed.isEmpty() && skipped.isEmpty();
        }
    }

    private ServerBuilder() { }

    /** Names of required permissions the bot lacks (empty = fine). */
    public static List<String> missingPermissions(Guild guild) {
        List<String> missing = new ArrayList<>();
        for (Permission permission : REQUIRED) {
            if (!guild.getSelfMember().hasPermission(permission)) missing.add(permission.getName());
        }
        return missing;
    }

    public static SetupPlanner.Existing existingOf(Guild guild) {
        return new SetupPlanner.Existing() {
            @Override public boolean role(String name) {
                return findRole(guild, name) != null;
            }

            @Override public boolean category(String name) {
                return !guild.getCategoriesByName(name, true).isEmpty();
            }

            @Override public boolean channel(Theme.Kind kind, String name, String categoryName) {
                return findChannelId(guild, kind, name, guild.getCategoriesByName(categoryName, true).stream().findFirst().orElse(null)) != null;
            }
        };
    }

    /** Builds with the standard limits (10 minutes, 3 failed requests in a row) and no progress listener. */
    public static Result build(Guild guild, SetupPlanner.Plan plan) {
        return build(guild, plan, BuildControl.standard(), null);
    }

    /**
     * @param control  decides before each Discord call whether it may be made
     * @param progress called from this thread after an item when a progress message is due; may be null
     */
    public static Result build(Guild guild, SetupPlanner.Plan plan, BuildControl control, Consumer<BuildReport> progress) {
        BuildReport report = new BuildReport();
        BuildRun run = new BuildRun(control, report, ServerBuilder::errorCode, progress);
        Map<String, String> ids = new LinkedHashMap<>();
        Map<String, Role> roles = new HashMap<>();
        List<Role> staffRoles = new ArrayList<>();
        Map<String, Category> categories = new HashMap<>();

        for (Theme.RoleDef def : plan.theme().roles()) {
            if (!plan.has(def.key())) continue;
            String label = BuildReport.label(SetupPlanner.Type.ROLE, def.name());
            try {
                Role role = findRole(guild, def.name());
                if (role != null) {
                    report.reused(label);
                } else {
                    role = createRole(guild, def, run, label);
                }
                if (role == null) continue;
                roles.put(def.key(), role);
                ids.put(def.key(), role.getId());
                if (def.staff()) staffRoles.add(role);
            } catch (RuntimeException e) {
                report.failed(label, FailureKind.OTHER, e.getMessage());
            } finally {
                run.tick();
            }
        }

        for (Theme.CategoryDef catDef : plan.theme().categories()) {
            if (!plan.has(catDef.key())) continue;
            String catLabel = BuildReport.label(SetupPlanner.Type.CATEGORY, catDef.name());
            Category category = null;
            try {
                category = guild.getCategoriesByName(catDef.name(), true).stream().findFirst().orElse(null);
                if (category != null) {
                    report.reused(catLabel);
                } else {
                    category = run.attempt(SetupPlanner.Type.CATEGORY, catLabel, () -> {
                        ChannelAction<Category> action = guild.createCategory(catDef.name());
                        overwrites(guild, action, catDef.access(), staffRoles, false);
                        return action.complete();
                    });
                    if (category != null) report.created(catLabel);
                }
                if (category != null) {
                    categories.put(catDef.key(), category);
                    ids.put(catDef.key(), category.getId());
                }
            } catch (RuntimeException e) {
                report.failed(catLabel, FailureKind.OTHER, e.getMessage());
                category = null;
            } finally {
                run.tick();
            }
            if (category == null) {
                // Without its category none of its channels can be made: list each one so a binding to it is explained.
                List<String> labels = new ArrayList<>();
                for (Theme.ChannelDef def : catDef.channels()) {
                    if (plan.has(def.key())) labels.add(BuildReport.label(typeOf(def), def.name()));
                }
                report.skipChannelsOf(catDef.name(), labels);
                continue;
            }

            final Category parent = category;
            for (Theme.ChannelDef def : catDef.channels()) {
                if (!plan.has(def.key())) continue;
                SetupPlanner.Type type = typeOf(def);
                String label = BuildReport.label(type, def.name());
                try {
                    String existing = findChannelId(guild, def.kind(), def.name(), parent);
                    if (existing != null) {
                        report.reused(label);
                        ids.put(def.key(), existing);
                        continue;
                    }
                    String id;
                    if (def.kind() == Theme.Kind.VOICE) {
                        id = run.attempt(type, label, () -> {
                            ChannelAction<VoiceChannel> action = parent.createVoiceChannel(def.name());
                            overwrites(guild, action, def.access(), staffRoles, true);
                            return action.complete().getId();
                        });
                    } else {
                        id = run.attempt(type, label, () -> {
                            ChannelAction<TextChannel> action = parent.createTextChannel(def.name());
                            if (!def.topic().isBlank()) action.setTopic(def.topic());
                            overwrites(guild, action, def.access(), staffRoles, false);
                            return action.complete().getId();
                        });
                    }
                    if (id != null) {
                        ids.put(def.key(), id);
                        report.created(label);
                    }
                } catch (RuntimeException e) {
                    report.failed(label, FailureKind.OTHER, e.getMessage());
                } finally {
                    run.tick();
                }
            }
        }
        return new Result(List.copyOf(report.created()), List.copyOf(report.reused()), List.copyOf(report.failed()),
                List.copyOf(report.skipped()), ids);
    }

    private static SetupPlanner.Type typeOf(Theme.ChannelDef def) {
        return def.kind() == Theme.Kind.VOICE ? SetupPlanner.Type.VOICE : SetupPlanner.Type.TEXT;
    }

    /** Discord's JSON error code of a failure (looking through wrapped exceptions), or 0 when it carries none. */
    static int errorCode(RuntimeException e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof ErrorResponseException response) return response.getErrorCode();
            if (t.getCause() == t) break;
        }
        return 0;
    }

    /**
     * Makes one role. The bot can only hand out permissions it has itself, so when the call with permissions
     * fails for a reason that is not a limit, the role is made again without them and the report says so.
     * Returns null when no role was made (the report says why).
     */
    private static Role createRole(Guild guild, Theme.RoleDef def, BuildRun run, String label) {
        EnumSet<Permission> permissions = EnumSet.noneOf(Permission.class);
        for (String name : def.permissions()) permissions.add(Permission.valueOf(name));
        BuildReport report = run.report();

        BuildRun.Attempt<Role> first = run.call(SetupPlanner.Type.ROLE, () -> guild.createRole().setName(def.name())
                .setColor(def.color()).setHoisted(def.hoist()).setMentionable(false).setPermissions(permissions).complete());
        if (first.blocked()) {
            report.skipped(label, first.blockedReason());
            return null;
        }
        if (first.ok()) {
            report.created(label);
            return first.value();
        }
        boolean retry = !permissions.isEmpty()
                && (first.failure() == FailureKind.PERMISSION || first.failure() == FailureKind.OTHER);
        if (!retry) {
            report.failed(label, first.failure(), first.detail());
            return null;
        }
        BuildRun.Attempt<Role> second = run.call(SetupPlanner.Type.ROLE, () -> guild.createRole().setName(def.name())
                .setColor(def.color()).setHoisted(def.hoist()).setMentionable(false).complete());
        if (second.ok()) {
            report.created(label);
            report.failed(label, first.failure(), "made without its permissions: " + first.detail() + ". Add them by hand.");
            return second.value();
        }
        if (second.failure() != null) report.failed(label, second.failure(), second.detail());
        else report.failed(label, first.failure(), first.detail());
        return null;
    }

    /** Applies who-can-see-what to a channel that is about to be created. Always explicit, never relying on inheritance. */
    private static void overwrites(Guild guild, ChannelAction<?> action, Theme.Access access, List<Role> staffRoles, boolean voice) {
        EnumSet<Permission> none = EnumSet.noneOf(Permission.class);
        Role everyone = guild.getPublicRole();
        switch (access) {
            case PUBLIC -> { }
            case READ_ONLY -> {
                action.addPermissionOverride(everyone, none, EnumSet.of(Permission.MESSAGE_SEND));
                for (Role staff : staffRoles) action.addPermissionOverride(staff, EnumSet.of(Permission.MESSAGE_SEND), none);
                action.addPermissionOverride(guild.getSelfMember(), EnumSet.of(Permission.MESSAGE_SEND, Permission.MESSAGE_EMBED_LINKS), none);
            }
            case STAFF -> {
                action.addPermissionOverride(everyone, none, EnumSet.of(Permission.VIEW_CHANNEL));
                EnumSet<Permission> allow = voice
                        ? EnumSet.of(Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT)
                        : EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY);
                for (Role staff : staffRoles) action.addPermissionOverride(staff, allow, none);
                // The bot posts logs here, so it must be able to see the channel too.
                action.addPermissionOverride(guild.getSelfMember(),
                        EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_EMBED_LINKS, Permission.MESSAGE_HISTORY), none);
            }
        }
    }

    private static Role findRole(Guild guild, String name) {
        for (Role role : guild.getRolesByName(name, true)) {
            if (!role.isManaged() && !role.isPublicRole()) return role;
        }
        return null;
    }

    /** The id of a matching channel: inside the category first, then anywhere in the server. Null if there is none. */
    private static String findChannelId(Guild guild, Theme.Kind kind, String name, Category category) {
        String wanted = name.toLowerCase(Locale.ROOT);
        if (category != null) {
            if (kind == Theme.Kind.VOICE) {
                for (VoiceChannel c : category.getVoiceChannels()) if (c.getName().toLowerCase(Locale.ROOT).equals(wanted)) return c.getId();
            } else {
                for (TextChannel c : category.getTextChannels()) if (c.getName().toLowerCase(Locale.ROOT).equals(wanted)) return c.getId();
            }
        }
        if (kind == Theme.Kind.VOICE) {
            return guild.getVoiceChannelsByName(name, true).stream().findFirst().map(VoiceChannel::getId).orElse(null);
        }
        return guild.getTextChannelsByName(name, true).stream().findFirst().map(TextChannel::getId).orElse(null);
    }
}
