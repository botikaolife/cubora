package com.mcserver.discordbot.setup;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.channel.attribute.ICategorizableChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.managers.channel.concrete.TextChannelManager;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Creates the roles, categories and channels of a {@link SetupPlanner.Plan} in a real server.
 *
 * {@link #build} deletes nothing; {@link #clean} deletes what an admin agreed to. Existing things are reused untouched, except the ones the plan restyles. Blocking calls ({@code complete()}),
 * so run it on a worker thread, never on a JDA event thread. JDA's rate limiter spaces the requests, and
 * one failing step never stops the rest, except where {@link BuildControl} says the build must stop (time
 * spent, three failed requests in a row) or a Discord limit is reached for that kind of item. Every item is
 * listed in the {@link Result}: created, reused, failed, or skipped (never tried, with the reason).
 * No role made here gets Administrator.
 */
public final class ServerBuilder {

    /** What the bot must have in the server before a build starts. */
    public static final List<Permission> REQUIRED = List.of(
            Permission.MANAGE_ROLES, Permission.MANAGE_CHANNEL, Permission.VIEW_CHANNEL,
            Permission.MESSAGE_SEND, Permission.MESSAGE_EMBED_LINKS, Permission.MESSAGE_HISTORY);

    /**
     * @param skipped items the build never tried, each with the reason; not failures of the item itself
     * @param ids     part key to Discord id, for everything that is there now
     * @param made    the parts this build made or restyled, to be remembered for the next run
     * @param fresh   keys of the roles and channels that did not exist before
     */
    public record Result(List<String> created, List<String> restyled, List<String> reused, List<String> failed, List<String> skipped,
                         Map<String, String> ids, Map<String, MadeItems.Made> made, Set<String> fresh) {
        /** True if everything asked for was created or already there. */
        public boolean clean() {
            return failed.isEmpty() && skipped.isEmpty();
        }
    }

    private static final long RENAME_WAIT_SECONDS = 20;

    private ServerBuilder() { }

    /** Names of required permissions the bot lacks (empty = fine). */
    public static List<String> missingPermissions(Guild guild) {
        List<String> missing = new ArrayList<>();
        for (Permission permission : REQUIRED) {
            if (!guild.getSelfMember().hasPermission(permission)) missing.add(permission.getName());
        }
        return missing;
    }

    /** What the server has now, for {@link ServerMatch}. */
    public static ServerMatch.Snapshot snapshot(Guild guild) {
        List<ServerMatch.Thing> things = new ArrayList<>();
        for (Role role : guild.getRoles()) {
            if (!role.isManaged() && !role.isPublicRole()) things.add(new ServerMatch.Thing(role.getId(), SetupPlanner.Type.ROLE, role.getName(), null));
        }
        for (Category category : guild.getCategories()) {
            things.add(new ServerMatch.Thing(category.getId(), SetupPlanner.Type.CATEGORY, category.getName(), null));
        }
        for (TextChannel channel : guild.getTextChannels()) {
            things.add(new ServerMatch.Thing(channel.getId(), SetupPlanner.Type.TEXT, channel.getName(), channel.getParentCategoryId()));
        }
        for (VoiceChannel channel : guild.getVoiceChannels()) {
            things.add(new ServerMatch.Thing(channel.getId(), SetupPlanner.Type.VOICE, channel.getName(), channel.getParentCategoryId()));
        }
        int known = guild.getCategories().size() + guild.getTextChannels().size() + guild.getVoiceChannels().size();
        long bots = guild.getMembers().stream().filter(m -> m.getUser().isBot()).count();
        // The member count comes from Discord itself, so people the cache does not know yet still count as people.
        return new ServerMatch.Snapshot(things, guild.getChannels().size() - known, (int) (guild.getMemberCount() - bots));
    }

    /**
     * Builds the plan.
     *
     * @param control  decides before each Discord call whether it may be made
     * @param sort     put the categories in the theme's order, before any others, and restyled channels in them; only right for the first build
     * @param progress called from this thread after an item when a progress message is due; may be null
     */
    public static Result build(Guild guild, SetupPlanner.Plan plan, BuildControl control, boolean sort, Consumer<BuildReport> progress) {
        BuildReport report = new BuildReport();
        BuildRun run = new BuildRun(control, report, ServerBuilder::errorCode, progress);
        Map<String, String> ids = new LinkedHashMap<>();
        Map<String, MadeItems.Made> made = new LinkedHashMap<>();
        Set<String> fresh = new HashSet<>();
        List<Role> staffRoles = new ArrayList<>();
        List<Role> adminRoles = new ArrayList<>();
        List<String> categoryOrder = new ArrayList<>();

        for (Theme.RoleDef def : plan.theme().roles()) {
            SetupPlanner.Item item = plan.item(def.key());
            if (item == null) continue;
            String label = BuildReport.label(SetupPlanner.Type.ROLE, item.shownName());
            try {
                Role role = item.match() == null ? null : guild.getRoleById(item.match().id());
                if (role == null) {
                    role = createRole(guild, def, run, label);
                    if (role != null) {
                        made.put(def.key(), new MadeItems.Made(role.getId(), def.name()));
                        fresh.add(def.key());
                    }
                } else {
                    final Role found = role;
                    boolean done = settle(item, label, run, () -> found.getManager().setName(def.name()).setColor(def.color())
                            .timeout(RENAME_WAIT_SECONDS, TimeUnit.SECONDS).complete());
                    if (done) made.put(def.key(), new MadeItems.Made(role.getId(), def.name()));
                    // The Owner role is red, also one that keeps its name.
                    if (!done && def.key().equals("owner") && found.getColorRaw() != def.color()) {
                        run.call(item.type(), () -> found.getManager().setColor(def.color()).complete());
                    }
                }
                if (role == null) continue;
                ids.put(def.key(), role.getId());
                if (def.staff()) staffRoles.add(role);
                if (def.key().equals("owner") || def.key().equals("admin")) adminRoles.add(role);
            } catch (RuntimeException e) {
                report.failed(label, FailureKind.OTHER, e.getMessage());
            } finally {
                run.tick();
            }
        }

        for (Theme.CategoryDef catDef : plan.theme().categories()) {
            SetupPlanner.Item catItem = plan.item(catDef.key());
            if (catItem == null) continue;
            String catLabel = BuildReport.label(SetupPlanner.Type.CATEGORY, catItem.shownName());
            Category category = null;
            try {
                category = catItem.match() == null ? null : guild.getCategoryById(catItem.match().id());
                if (category != null) {
                    final Category found = category;
                    boolean done = settle(catItem, catLabel, run, () -> found.getManager().setName(catDef.name())
                            .timeout(RENAME_WAIT_SECONDS, TimeUnit.SECONDS).complete());
                    if (done) made.put(catDef.key(), new MadeItems.Made(category.getId(), catDef.name()));
                } else {
                    category = run.attempt(SetupPlanner.Type.CATEGORY, catLabel, () -> {
                        ChannelAction<Category> action = guild.createCategory(catDef.name());
                        overwrites(guild, action, catDef.access(), staffRoles, adminRoles, false);
                        return action.complete();
                    });
                    if (category != null) {
                        report.created(catLabel);
                        made.put(catDef.key(), new MadeItems.Made(category.getId(), catDef.name()));
                    }
                }
                if (category != null) {
                    categoryOrder.add(category.getId());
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
                SetupPlanner.Item item = plan.item(def.key());
                if (item == null) continue;
                SetupPlanner.Type type = typeOf(def);
                String label = BuildReport.label(type, item.shownName());
                try {
                    String existing = item.match() == null ? null : item.match().id();
                    if (existing != null && guild.getGuildChannelById(existing) != null) {
                        // Later it stays wherever the admin has moved it.
                        if (sort && item.restyled() && guild.getGuildChannelById(existing) instanceof ICategorizableChannel channel
                                && !parent.getId().equals(channel.getParentCategoryId())) {
                            run.call(type, () -> channel.getManager().setParent(parent).complete());
                        }
                        boolean done = settle(item, label, run, () -> restyle(guild, def, existing));
                        if (done) made.put(def.key(), new MadeItems.Made(existing, def.name()));
                        ids.put(def.key(), existing);
                        continue;
                    }
                    String id;
                    if (def.kind() == Theme.Kind.VOICE) {
                        id = run.attempt(type, label, () -> {
                            ChannelAction<VoiceChannel> action = parent.createVoiceChannel(def.name());
                            overwrites(guild, action, def.access(), staffRoles, adminRoles, true);
                            return action.complete().getId();
                        });
                    } else {
                        id = run.attempt(type, label, () -> {
                            ChannelAction<TextChannel> action = parent.createTextChannel(def.name());
                            if (!def.topic().isBlank()) action.setTopic(def.topic());
                            overwrites(guild, action, def.access(), staffRoles, adminRoles, false);
                            return action.complete().getId();
                        });
                    }
                    if (id != null) {
                        ids.put(def.key(), id);
                        made.put(def.key(), new MadeItems.Made(id, def.name()));
                        fresh.add(def.key());
                        report.created(label);
                    }
                } catch (RuntimeException e) {
                    report.failed(label, FailureKind.OTHER, e.getMessage());
                } finally {
                    run.tick();
                }
            }
        }
        if (sort && categoryOrder.size() > 1) {
            // Only the order on the screen: when it fails, everything is still there.
            run.call(SetupPlanner.Type.CATEGORY, () -> guild.modifyCategoryPositions()
                    .sortOrder(Comparator.comparingInt(c -> place(categoryOrder, c.getId()))).complete());
        }
        return new Result(List.copyOf(report.created()), List.copyOf(report.restyled()), List.copyOf(report.reused()),
                List.copyOf(report.failed()), List.copyOf(report.skipped()), ids, made, Set.copyOf(fresh));
    }

    /** What {@link #clean} did. @param ids what is gone now */
    public record Cleaned(List<String> deleted, List<String> failed, Set<String> ids) {
        static final Cleaned NOTHING = new Cleaned(List.of(), List.of(), Set.of());
    }

    /**
     * Deletes old channels, categories and roles after a build. A channel that stays but stood in an old category moves
     * to its new one first.
     *
     * @param old what the admin saw in the list and agreed to
     */
    static Cleaned clean(Guild guild, SetupPlanner.Plan plan, Result built, List<OldThings.Old> old, BuildControl control) {
        BuildReport report = new BuildReport();
        BuildRun run = new BuildRun(control, report, ServerBuilder::errorCode, null);
        Set<String> going = new HashSet<>();
        for (OldThings.Old one : old) going.add(one.id());
        for (SetupPlanner.Item item : plan.items()) {
            if (item.match() == null || item.parentKey() == null) continue;
            Category home = built.ids().get(item.parentKey()) == null ? null : guild.getCategoryById(built.ids().get(item.parentKey()));
            if (home != null && guild.getGuildChannelById(item.match().id()) instanceof ICategorizableChannel channel
                    && channel.getParentCategoryId() != null && going.contains(channel.getParentCategoryId())) {
                run.call(item.type(), () -> channel.getManager().setParent(home).complete());
            }
        }
        List<OldThings.Old> order = new ArrayList<>(old);
        order.sort(Comparator.comparingInt(one -> one.role() ? 2 : one.kind().equals("category") ? 1 : 0));
        List<String> deleted = new ArrayList<>();
        Set<String> gone = new HashSet<>();
        for (OldThings.Old one : order) {
            SetupPlanner.Type type = one.role() ? SetupPlanner.Type.ROLE : SetupPlanner.Type.TEXT;
            BuildRun.Attempt<Boolean> attempt = run.call(type, () -> {
                Role role = one.role() ? guild.getRoleById(one.id()) : null;
                GuildChannel channel = one.role() ? null : guild.getGuildChannelById(one.id());
                if (role != null) role.delete().reason("Old, deleted by /setup").complete();
                else if (channel != null) channel.delete().reason("Old, deleted by /setup").complete();
                return true;
            });
            if (attempt.ok()) {
                deleted.add(one.label());
                gone.add(one.id());
            } else if (attempt.blocked()) report.skipped(one.label(), attempt.blockedReason());
            else report.failed(one.label(), attempt.failure(), "Not deleted. " + attempt.detail());
        }
        List<String> failed = new ArrayList<>(report.failed());
        failed.addAll(report.skipped());
        return new Cleaned(List.copyOf(deleted), List.copyOf(failed), Set.copyOf(gone));
    }

    private static int place(List<String> order, String id) {
        int at = order.indexOf(id);
        return at < 0 ? order.size() : at;
    }

    /** Keeps a found item as it is, or gives it the theme's look when the plan says so. @return true if it was restyled */
    private static boolean settle(SetupPlanner.Item item, String label, BuildRun run, BuildRun.Call<Void> restyle) {
        if (!item.restyled()) {
            run.report().reused(label);
            return false;
        }
        BuildRun.Attempt<Void> attempt = run.call(item.type(), restyle);
        if (attempt.ok()) {
            run.report().restyled(label);
            return true;
        }
        if (attempt.blocked()) run.report().skipped(label, attempt.blockedReason());
        else run.report().failed(label, attempt.failure(), "It keeps the name " + item.match().currentName()
                + ". Discord allows two new names per channel in 10 minutes, so try /setup again a bit later.");
        return false;
    }

    /** Runs inside {@code run.call}. The wait is short: a channel renamed twice already would otherwise block for minutes. */
    private static Void restyle(Guild guild, Theme.ChannelDef def, String id) {
        if (def.kind() == Theme.Kind.VOICE) {
            guild.getVoiceChannelById(id).getManager().setName(def.name()).timeout(RENAME_WAIT_SECONDS, TimeUnit.SECONDS).complete();
        } else {
            TextChannelManager manager = guild.getTextChannelById(id).getManager().setName(def.name());
            if (!def.topic().isBlank()) manager = manager.setTopic(def.topic());
            manager.timeout(RENAME_WAIT_SECONDS, TimeUnit.SECONDS).complete();
        }
        return null;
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
    private static void overwrites(Guild guild, ChannelAction<?> action, Theme.Access access, List<Role> staffRoles, List<Role> adminRoles, boolean voice) {
        EnumSet<Permission> none = EnumSet.noneOf(Permission.class);
        Role everyone = guild.getPublicRole();
        switch (access) {
            case PUBLIC -> { }
            case READ_ONLY, NEWS -> {
                action.addPermissionOverride(everyone, none, EnumSet.of(Permission.MESSAGE_SEND));
                for (Role staff : access == Theme.Access.NEWS ? adminRoles : staffRoles) action.addPermissionOverride(staff, EnumSet.of(Permission.MESSAGE_SEND), none);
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
}
