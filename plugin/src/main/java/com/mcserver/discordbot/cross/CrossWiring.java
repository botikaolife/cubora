package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.linking.LinkCommand;
import com.mcserver.discordbot.commands.ModuleCommands;
import com.mcserver.discordbot.game.GameplayModule;
import com.mcserver.discordbot.game.clan.ClanStore;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.guild.DiscordTasks;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.events.EventCommand;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.settings.ModuleLifecycle;
import com.mcserver.discordbot.util.ModerationStore;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the cross-platform modules and ties each to its switch, the same way {@code CommunityWiring} does:
 * commands, timers and Bukkit listeners exist only while the module runs; Discord listeners ask first.
 */
public final class CrossWiring {

    private final CrossContext ctx;
    private final ModuleCommands moduleCommands;
    private final Interactions interactions;
    private final ModerationStore cases;
    private final List<Object> listeners = new ArrayList<>();

    public CrossWiring(CrossContext ctx, ModuleCommands moduleCommands, Interactions interactions, ModerationStore cases) {
        this.ctx = ctx;
        this.moduleCommands = moduleCommands;
        this.interactions = interactions;
        this.cases = cases;
    }

    /** The owner's linking rules, read from the settings each time. */
    public static LinkStore.Policy linkPolicy(CrossContext ctx) {
        return new LinkStore.Policy() {
            @Override public boolean open() { return ctx.running(CrossModules.ACCOUNTS); }
            @Override public long codeSeconds() { return ctx.game.settings().getInt("accounts.code-minutes") * 60; }
            @Override public long relinkCooldownSeconds() { return ctx.game.settings().getInt("accounts.relink-cooldown-hours") * 3600; }
        };
    }

    /** Builds and binds everything. {@code link} belongs to the accounts module. */
    public void start(GameplayModule gameplay, EventCommand events, LinkCommand link, String prefix,
                      java.util.function.Predicate<String> builtIn) {
        ctx.links.setPolicy(linkPolicy(ctx));
        AccountStore accounts = new AccountStore(ctx.db);
        Cursors cursors = new Cursors(ctx.db);

        link.setAccount(new AccountView(ctx, accounts));
        bind(CrossModules.ACCOUNTS, null, link);
        bind(CrossModules.CARDS, null, new PlayerCommand(ctx, accounts));

        RankSyncStore rankStore = new RankSyncStore(ctx.db);
        RankGrants grants = new RankGrants(ctx.plugin);
        RankSync ranks = new RankSync(ctx, rankStore, grants);
        listeners.add(ranks);
        ctx.effects.onChange(discordId -> {
            ranks.linkChanged(discordId);
            java.util.UUID player = ctx.links.getUuidByDiscordId(discordId); // null after an unlink
            if (player != null) ctx.game.custom().automation.linked(player);
            else {
                java.util.List<LinkStore.HistoryRow> last = ctx.links.historyOf(discordId, 1);
                if (!last.isEmpty()) player = last.get(0).uuid();
                ctx.game.api().linked(player, discordId, false);
                return;
            }
            ctx.game.api().linked(player, discordId, true);
        });
        NameTags tags = new NameTags(ctx);
        OpAdmin operators = new OpAdmin(ctx);
        listeners.add(tags);
        org.bukkit.command.PluginCommand incall = ctx.plugin.getCommand("incall");
        ModuleLifecycle rankListeners = new ModuleLifecycle() {
            @Override public void enable() {
                Bukkit.getPluginManager().registerEvents(ranks, ctx.plugin);
                Bukkit.getPluginManager().registerEvents(grants, ctx.plugin);
                Bukkit.getPluginManager().registerEvents(tags, ctx.plugin);
                if (incall != null) incall.setExecutor((sender, command, label, args) -> {
                    tags.inCall(sender);
                    return true;
                });
            }

            @Override public void disable() {
                HandlerList.unregisterAll((org.bukkit.event.Listener) ranks);
                HandlerList.unregisterAll(grants);
                grants.clear();
                HandlerList.unregisterAll((org.bukkit.event.Listener) tags);
                tags.clear();
                if (incall != null) incall.setExecutor((sender, command, label, args) -> {
                    com.mcserver.discordbot.game.util.Msg.err(sender, "Rank sync is turned off on this server.");
                    return true;
                });
            }
        };
        bind(CrossModules.RANKSYNC, DiscordTasks.all(rankListeners, ctx.tasks.repeating("Rank sync", 60, ranks::tick),
                        ctx.tasks.repeating("Name tags", 10, tags::tick), ctx.tasks.repeating("Discord operators", 30, operators::tick)),
                new RankSyncCommand(ctx, rankStore, ranks));

        ModSync modSync = new ModSync(ctx, new MirrorStore(ctx.db), cursors, cases);
        listeners.add(modSync);
        cases.onAction(a -> {
            if (ctx.modules.isOn(a.guildId(), CrossModules.MODSYNC)) modSync.onAction(a);
        });
        bind(CrossModules.MODSYNC, ctx.tasks.repeating("Moderation sync", 15, modSync::tick), new ModSyncCommand(ctx, cases));

        bind(CrossModules.APPEALS, null, new McAppealCommand(ctx));

        EventsInGame inGame = new EventsInGame(ctx, events);
        gameplay.bindFromDiscordSide("events", CrossModules.EVENTSYNC, inGame);
        ctx.manager.bind(CrossModules.EVENTSYNC, ctx.tasks.repeating("Event reminders in Minecraft", 60, inGame::tick));

        NotifyStore notifyStore = new NotifyStore(ctx.db);
        Notifier notifier = new Notifier(ctx, notifyStore, cursors);
        bind(CrossModules.NOTIFY, ctx.tasks.repeating("Notifications", 30, notifier::tick), new NotifyCommand(ctx, notifyStore, notifier));

        FeedsCommand feeds = new FeedsCommand(ctx, new FeedStore(ctx.db), cursors);
        bind(CrossModules.FEEDS, ctx.tasks.repeating("Minecraft feeds", 15, feeds::tick), feeds);

        MoneyCommand money = new MoneyCommand(ctx, accounts, new PaymentStore(ctx.db));
        interactions.register(MoneyCommand.KEY, CrossModules.MONEY, money);
        bind(CrossModules.MONEY, null, money);

        RemoteCommand remote = new RemoteCommand(ctx);
        interactions.register(RemoteCommand.KEY, CrossModules.REMOTE, remote);
        bind(CrossModules.REMOTE, null, remote);

        SettingsOnDiscord settings = new SettingsOnDiscord(ctx);
        interactions.register(SettingsOnDiscord.KEY, CrossModules.SETTINGS, settings);
        bind(CrossModules.SETTINGS, null, settings);

        SettingVoteCommand votes = new SettingVoteCommand(ctx, new SettingVoteStore(ctx.db));
        interactions.register(SettingVoteCommand.KEY, CrossModules.SETTINGVOTES, votes);
        bind(CrossModules.SETTINGVOTES, ctx.tasks.repeating("Votes on server settings", 15, votes::tick), votes);

        ClanSyncStore clanLinks = new ClanSyncStore(ctx.db);
        ClanStore clans = new ClanStore(ctx.db, new EconomyStore(ctx.db)); // only read from: Minecraft decides about clans
        ClanSync clanSync = new ClanSync(ctx, clanLinks, clans);
        listeners.add(clanSync);
        ctx.game.clans().relay(clanSync);
        bind(CrossModules.CLANSYNC, ctx.tasks.repeating("Teams on Discord", 60, clanSync::tick), new ClanCommand(ctx, clanLinks, clans, clanSync));

        GameEventCommand gameEvents = new GameEventCommand(ctx, new EventPostStore(ctx.db), ctx.game.gameEvents().store());
        interactions.register(GameEventCommand.KEY, CrossModules.EVENTCAST, gameEvents);
        bind(CrossModules.EVENTCAST, ctx.tasks.repeating("Game events on Discord", 15, gameEvents::tick), gameEvents);

        automation(prefix, builtIn);

        OpsCommand ops = new OpsCommand(ctx);
        interactions.register(OpsCommand.KEY, CrossModules.OPSCAST, ops);
        bind(CrossModules.OPSCAST, hook(() -> ctx.game.ops().alerts.discord(ops::post), () -> ctx.game.ops().alerts.discord(null)), ops);
        MyDataCommand myData = new MyDataCommand(ctx);
        bind(CrossModules.MYDATA, hook(() -> ctx.game.ops().privacy.courier(myData), () -> ctx.game.ops().privacy.courier(null)), myData);
    }

    private static ModuleLifecycle hook(Runnable on, Runnable off) {
        return new ModuleLifecycle() {
            @Override public void enable() { on.run(); }
            @Override public void disable() { off.run(); }
        };
    }

    private void automation(String prefix, java.util.function.Predicate<String> builtIn) {
        AutomationOnDiscord automation = new AutomationOnDiscord(ctx, prefix, builtIn);
        listeners.add(automation);
        ctx.game.custom().automation.alerts(automation::alert);
        bind(CrossModules.AUTOCAST, hook(() -> ctx.game.custom().runner.discord(automation), () -> ctx.game.custom().runner.discord(null)), automation);
    }

    private void bind(String moduleId, ModuleLifecycle extra, BotCommand... commands) {
        moduleCommands.own(moduleId, commands);
        ModuleLifecycle owned = moduleCommands.lifecycle(moduleId);
        ctx.manager.bind(moduleId, extra == null ? owned : DiscordTasks.all(owned, extra));
    }

    /** The JDA listeners to add to the bot. */
    public List<Object> listeners() {
        return List.copyOf(listeners);
    }

    public void shutdown() {
        ctx.shutdown();
    }
}
