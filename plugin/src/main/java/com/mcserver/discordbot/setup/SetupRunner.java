package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.support.RulesService;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Plans and runs one build, for the {@code /setup} wizard and for a new empty server that is built by itself. One
 * build per server at a time, on its own worker thread.
 */
public class SetupRunner {

    /**
     * What a build is asked to do.
     *
     * @param chatId       the shared chat channel an admin picked, or null
     * @param restyleFound also give the theme's names to channels the server already had
     * @param delete       ids of old things to delete: only what the admin saw in a list and agreed to
     */
    public record Order(SetupChoices choices, String chatId, boolean restyleFound, Set<String> delete) { }

    /**
     * A plan and everything the preview says about it.
     *
     * @param untouched the server is as Discord makes it
     * @param old       what the server has and the plan does not use
     */
    record Draft(SetupPlanner.Plan plan, SetupPreflight.Result check, List<String> missing, boolean untouched, List<OldThings.Old> old) {
        public boolean ready() {
            return missing.isEmpty() && check.ok();
        }

        /** Every reason why the build is off, one line each. */
        public List<String> problems() {
            List<String> all = new ArrayList<>();
            if (!missing.isEmpty()) all.add("I need more permissions: " + String.join(", ", missing) + ". The easiest way is to give my role Administrator.");
            all.addAll(check.blockers());
            return all;
        }
    }

    private final ThemeLoader.Library library;
    private final SetupService service;
    private final SetupContent content;
    private final DiscordAudit audit;
    private final Consumer<String> warn;
    private final GuildBuildGuard guard = new GuildBuildGuard();
    /** The progress of a build that runs now, by Discord server. */
    private volatile String launcherAddress;
    private volatile String launcherBedrock = "";
    private final Map<String, String> progress = new ConcurrentHashMap<>();
    /** The summary of the last build since the start, by Discord server. */
    private final Map<String, MessageEmbed> last = new ConcurrentHashMap<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Cubora-Setup");
        t.setDaemon(true);
        return t;
    });

    SetupRunner(ThemeLoader.Library library, SetupService service, SetupContent content, DiscordAudit audit, Consumer<String> warn) {
        this.library = library;
        this.service = service;
        this.content = content;
        this.audit = audit;
        this.warn = warn;
    }

    /** @param themeFolder where the owner's own themes are; made when it is missing */
    public static SetupRunner create(File themeFolder, SetupService service, SettingsStore settings, RulesService rules, DiscordAudit audit,
                                     Predicate<String> ticketDesk, String version, String website, Consumer<String> warn) {
        themeFolder.mkdirs();
        return new SetupRunner(ThemeLoader.load(themeFolder, warn), service,
                new SetupContent(settings, rules, ticketDesk, new SetupContent.Facts(version, website)), audit, warn);
    }

    /** What a build that runs now is doing, or null. */
    String progress(String guildId) {
        return progress.get(guildId);
    }

    /** The summary of the last build since the server started, or null. */
    MessageEmbed last(String guildId) {
        return last.get(guildId);
    }

    /** Posts the message of one part again. */
    void repost(Guild guild, String part, TextChannel channel, String actorId) {
        audit.record(guild.getId(), actorId, "setup.post", channel.getId(), part);
        content.send(guild, part, channel, made(guild), color(guild), error -> warn.accept("Could not post " + part + " in " + guild.getName() + ": " + error));
    }

    /**
     * Sets the address people join with and shows it everywhere on this Discord server.
     *
     * @param actorId who did it
     * @return why not, or null
     */
    public String address(Guild guild, String text, String actorId) {
        String problem = ServerAddress.problem(text.strip());
        if (problem == null) changeAddress(guild, text.strip(), false, actorId);
        return problem;
    }

    /** For the Discord servers that are only built later. */
    void rememberLauncherAddress(String address, String bedrock) {
        launcherAddress = address;
        launcherBedrock = bedrock;
    }

    /** The address the launcher opened. A Discord server where someone chose another one by hand keeps that. */
    public void addressFromLauncher(Guild guild, String address, String bedrock) {
        if (!service.isConfigured(guild.getId()) || !service.addressIsOurs(guild.getId())) return;
        boolean phones = !service.bedrock(guild.getId()).equals(bedrock);
        if (phones) service.storeBedrock(guild.getId(), bedrock);
        String before = service.address(guild.getId());
        changeAddress(guild, address, true, guild.getSelfMember().getId());
        if (phones && before.equals(address)) showAddress(guild);
    }

    private void changeAddress(Guild guild, String address, boolean auto, String actorId) {
        String before = service.address(guild.getId());
        if (before.equals(address)) return;
        service.storeAddress(guild.getId(), address, auto);
        audit.record(guild.getId(), actorId, "setup.address", address, "");
        showAddress(guild);
        if (!address.isEmpty()) ServerAddress.announce(guild, service, made(guild), address, before.isEmpty());
    }

    /** Writes the present address and version where members look, without announcing anything. */
    void refresh(Guild guild) {
        try {
            showAddress(guild);
        } catch (RuntimeException e) {
            warn.accept("Could not show the address in " + guild.getName() + ": " + e.getMessage());
        }
    }

    /**
     * Takes over a Discord server that Cubora built for another Minecraft server: the channels and roles that are there
     * become the ones of this server. Nothing is made, renamed or deleted here.
     *
     * @return false when this server does not look like one Cubora built
     */
    boolean adopt(Guild guild) {
        ServerMatch.Snapshot now = ServerBuilder.snapshot(guild);
        Map<String, String> info = Adoption.infoChannels(guild);
        if (info.isEmpty() && !Adoption.looksBuilt(library, now, Adoption.ownChannels(guild))) return false;
        String guildId = guild.getId();
        if (!guard.tryStart(guildId)) return true;
        worker.execute(() -> {
            try {
                Adoption.Found found = Adoption.match(library, now);
                info.forEach((key, id) -> service.storeInfoChannel(guildId, key, id));
                service.remember(guildId, found.choices(), found.result());
                Look look = library.look(found.choices().look());
                service.configure(guild, found.plan(), found.result(), false, look == null ? "" : look.welcome(), Set.of());
                audit.record(guildId, guild.getSelfMember().getId(), "setup.adopt", found.plan().theme().id(), found.result().ids().size() + " parts taken over");
                warn.accept("Cubora had already built " + guild.getName() + ". Its " + found.result().ids().size() + " channels and roles are used again.");
                // The old address is only known from the channel name; what the launcher says now is newer.
                String old = Adoption.address(guild, info.get(SetupService.ADDRESS_CHANNEL));
                if (!old.isEmpty() && service.address(guildId).isEmpty()) service.storeAddress(guildId, old, true);
                Adoption.findMessages(guild, service, found.result().ids().get("announcements"), () -> Adoption.findMessages(guild, service,
                        found.result().ids().getOrDefault(SetupContent.JOIN, found.result().ids().get(Blueprint.CHAT)), () -> {
                    refresh(guild);
                    if (launcherAddress != null) addressFromLauncher(guild, launcherAddress, launcherBedrock);
                }));
            } catch (RuntimeException e) {
                warn.accept("Could not take over " + guild.getName() + ": " + e);
            } finally {
                guard.finish(guildId);
            }
        });
        return true;
    }

    private void showAddress(Guild guild) {
        content.refreshJoin(guild, made(guild), color(guild));
        ServerAddress.show(guild, service, service.address(guild.getId()));
    }

    private Map<String, String> made(Guild guild) {
        Map<String, String> ids = new HashMap<>();
        service.made(guild.getId()).items().forEach((key, item) -> ids.put(key, item.id()));
        return ids;
    }

    private Integer color(Guild guild) {
        SetupChoices choices = service.choices(guild.getId());
        Look look = choices == null ? null : library.look(choices.look());
        return look == null ? null : look.color();
    }

    public ThemeLoader.Library library() {
        return library;
    }

    public SetupService service() {
        return service;
    }

    /** What this order would do to the server now. @throws IllegalArgumentException in plain language when it cannot be built */
    Draft draft(Guild guild, Order order) {
        Theme theme = library.theme(order.choices());
        if (theme == null) throw new IllegalArgumentException("That theme is not installed any more. Pick another one.");
        ServerMatch.Snapshot now = ServerBuilder.snapshot(guild);
        String chat = order.chatId() != null ? order.chatId() : service.chatChannel(guild);
        ServerMatch match = new ServerMatch(now, service.made(guild.getId()), chat, order.restyleFound());
        SetupPlanner.Plan plan = SetupPlanner.plan(theme, Set.copyOf(Theme.FEATURES), match);
        return new Draft(plan, SetupPreflight.check(plan, facts(guild)), ServerBuilder.missingPermissions(guild), now.untouched(), OldThings.find(guild, plan, service.infoChannels(guild.getId())));
    }

    private static SetupPreflight.Facts facts(Guild guild) {
        return new SetupPreflight.Facts(guild.getRoles().size(), guild.getChannels().size(), item -> {
            var category = item.match() == null ? null : guild.getCategoryById(item.match().id());
            return category == null ? 0 : category.getChannels().size();
        }, guild.getSelfMember().getPermissions().stream().map(Permission::name).collect(Collectors.toSet()));
    }

    /**
     * Starts the build. The plan is made again on the worker, because the server may have changed since the preview.
     *
     * @param actorId  who asked for it, for the audit log
     * @param shown    gets a line now and then
     * @param done     gets the summary, and the result or null when the build broke off
     * @return false when a build already runs on this server
     */
    public boolean start(Guild guild, Order order, String actorId, Consumer<MessageEmbed> shown,
                         BiConsumer<MessageEmbed, ServerBuilder.Result> done) {
        String guildId = guild.getId();
        if (!guard.tryStart(guildId)) return false;
        progress.put(guildId, "Working");
        try {
            worker.execute(() -> {
                MessageEmbed summary;
                ServerBuilder.Result built = null;
                try {
                    Draft draft = draft(guild, order);
                    if (!draft.ready()) throw new IllegalStateException(String.join(" ", draft.problems()));
                    SetupPlanner.Plan plan = draft.plan();
                    int total = plan.items().size();
                    BuildControl control = BuildControl.standard();
                    // Later the admin may have put the categories in an order of their own.
                    boolean sort = draft.untouched() || order.restyleFound() && !service.isConfigured(guildId);
                    ServerBuilder.Result result = ServerBuilder.build(guild, plan, control, sort, report -> {
                        String line = BuildControl.progressLine(report.handled(), total);
                        progress.put(guildId, line);
                        shown.accept(building(plan.theme().name(), line));
                    });
                    built = result;
                    String opened = launcherAddress;
                    if (opened != null && service.address(guildId).isEmpty() && service.addressIsOurs(guildId)) {
                        service.storeAddress(guildId, opened, true);
                        service.storeBedrock(guildId, launcherBedrock);
                    }
                    service.remember(guildId, order.choices(), result);
                    // Only what is still no part of the plan; something may have changed since the admin agreed.
                    List<OldThings.Old> going = draft.old().stream().filter(one -> order.delete().contains(one.id())).toList();
                    ServerBuilder.Cleaned cleaned = ServerBuilder.Cleaned.NOTHING;
                    // A new name or a role's rights may fail; what matters is that everything new has its place.
                    boolean whole = complete(plan, result);
                    if (!going.isEmpty() && whole) {
                        progress.put(guildId, "Deleting " + going.size() + " old ones");
                        cleaned = ServerBuilder.clean(guild, plan, result, going, control);
                    }
                    Look look = library.look(order.choices().look());
                    List<String> configured = service.configure(guild, plan, result, order.chatId() != null, look == null ? "" : look.welcome(), cleaned.ids());
                    audit.record(guildId, actorId, "setup.build", plan.theme().id(), result.created().size() + " made, "
                            + result.restyled().size() + " restyled, " + result.failed().size() + " failed"
                            + (cleaned.deleted().isEmpty() ? "" : ", deleted " + String.join(", ", cleaned.deleted())));
                    content.post(guild, result, look == null ? null : look.color());
                    String chatId = service.chatChannel(guild) != null ? service.chatChannel(guild) : result.ids().get(Blueprint.CHAT);
                    content.showJoin(guild, result.ids(), chatId, look == null ? null : look.color());
                    TextChannel chat = chatId == null ? null : guild.getTextChannelById(chatId);
                    if (chat != null && chat.canTalk()) content.ready(guild, chat, look == null ? null : look.color());
                    // Last, so that a refused channel costs nothing else. Version and player count follow within a minute.
                    try {
                        ServerAddress.show(guild, service, service.address(guildId));
                    } catch (RuntimeException e) {
                        warn.accept("Could not show the address in " + guild.getName() + ": " + e.getMessage());
                    }
                    summary = summary(plan.theme().name(), result, configured, cleaned, !going.isEmpty() && !whole);
                } catch (RuntimeException e) {
                    warn.accept("Discord setup stopped in " + guild.getName() + ": " + e);
                    summary = EmbedUtil.base().setTitle("❌ Setup stopped").setDescription(SummaryView.stopped(e.getMessage())).build();
                } finally {
                    guard.finish(guildId);
                    progress.remove(guildId);
                }
                last.put(guildId, summary);
                done.accept(summary, built);
            });
        } catch (RuntimeException e) {
            guard.finish(guildId);
            progress.remove(guildId);
            throw e;
        }
        return true;
    }

    /** Whether every role and channel of the plan is there now, so that old ones can go without leaving a gap. */
    static boolean complete(SetupPlanner.Plan plan, ServerBuilder.Result result) {
        return plan.items().stream().allMatch(item -> result.ids().containsKey(item.key()));
    }

    static MessageEmbed building(String theme, String line) {
        return EmbedUtil.base().setTitle("🏗️ Building " + theme + "...").setDescription(line).build();
    }

    private static MessageEmbed summary(String theme, ServerBuilder.Result result, List<String> configured,
                                        ServerBuilder.Cleaned cleaned, boolean oldKept) {
        EmbedBuilder embed = EmbedUtil.base().setTitle(SummaryView.title(result.clean(), theme))
                .setDescription(SummaryView.counts(result.created().size(), result.restyled().size(), result.reused().size()));
        for (SummaryView.Field field : SummaryView.fields(configured, result.failed(), result.skipped())) {
            embed.addField(field.name(), field.value(), false);
        }
        if (!cleaned.deleted().isEmpty()) embed.addField("Deleted (" + cleaned.deleted().size() + ")", SummaryView.lines(cleaned.deleted()), false);
        if (!cleaned.failed().isEmpty()) embed.addField("Could not be deleted (" + cleaned.failed().size() + ")", SummaryView.lines(cleaned.failed()), false);
        if (oldKept) embed.addField("The old ones are still there", "Not everything could be made, so I deleted nothing. Fix the problem and run `/setup` again.", false);
        return embed.setFooter(SummaryView.FOOTER).build();
    }
}
