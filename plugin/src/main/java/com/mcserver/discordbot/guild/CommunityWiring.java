package com.mcserver.discordbot.guild;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.ModuleCommands;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.guild.antiraid.AntiRaidCommand;
import com.mcserver.discordbot.guild.apps.ApplicationCommand;
import com.mcserver.discordbot.guild.apps.ApplicationStore;
import com.mcserver.discordbot.guild.cases.CaseCommand;
import com.mcserver.discordbot.guild.cases.CaseNotes;
import com.mcserver.discordbot.guild.events.EventCommand;
import com.mcserver.discordbot.guild.events.EventStore;
import com.mcserver.discordbot.guild.logs.GameLog;
import com.mcserver.discordbot.guild.giveaway.GiveawayCommand;
import com.mcserver.discordbot.guild.giveaway.GiveawayStore;
import com.mcserver.discordbot.guild.logs.LogsCommand;
import com.mcserver.discordbot.guild.profile.ProfileCommand;
import com.mcserver.discordbot.guild.profile.ProfileStore;
import com.mcserver.discordbot.guild.roles.RoleMenuCommand;
import com.mcserver.discordbot.guild.roles.RoleMenuStore;
import com.mcserver.discordbot.guild.starboard.StarboardCommand;
import com.mcserver.discordbot.guild.status.BotActivity;
import com.mcserver.discordbot.guild.status.StatusBoardCommand;
import com.mcserver.discordbot.guild.suggest.SuggestionCommand;
import com.mcserver.discordbot.guild.suggest.SuggestionStore;
import com.mcserver.discordbot.guild.tickets.TicketDesk;
import com.mcserver.discordbot.guild.tickets.TicketStore;
import com.mcserver.discordbot.guild.tickets.TicketsCommand;
import com.mcserver.discordbot.guild.verify.VerifyCommand;
import com.mcserver.discordbot.guild.voice.VoiceCommand;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.settings.ModuleLifecycle;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.support.SettingsAccess;
import com.mcserver.discordbot.support.SupportService;
import com.mcserver.discordbot.util.LevelingStore;
import com.mcserver.discordbot.util.ModerationStore;
import net.dv8tion.jda.api.JDA;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;

/**
 * Builds the MAJOR-II Discord community modules and ties each to its module switch: its slash commands are in the
 * live command set only while the module runs, and its timer tasks only run then. Its JDA listeners stay attached,
 * but every handler first asks {@link GuildModules#isOn}, so a module that is off (for the plugin or for one server)
 * does nothing there.
 */
public final class CommunityWiring {

    private final Database db;
    private final ModuleManager manager;
    private final ModuleCommands moduleCommands;
    private final LinkStore links;
    private final LevelingStore levels;
    private final ModerationStore moderation;
    private final Supplier<JDA> jda;
    private final Supplier<StatusBoardCommand.Minecraft> minecraft;
    private final Runnable resync;

    private final GuildModules modules;
    private final GuildConfig config;
    private final DiscordAudit audit;
    private final Interactions interactions;
    private final DiscordTasks tasks;
    private volatile Runnable boardTick = () -> { };
    private StatusBoardCommand statusBoard;
    private final SuggestionStore suggestions;
    private final List<Object> listeners = new ArrayList<>();
    private TicketDesk desk;
    private Plugin plugin;
    private Supplier<List<String>> playing;
    private EventCommand events;
    private Supplier<String> activity = () -> "";

    public CommunityWiring(Database db, SettingsAccess settings, ModuleManager manager, ModuleCommands moduleCommands,
                           LinkStore links, LevelingStore levels, ModerationStore moderation, Supplier<JDA> jda,
                           Supplier<StatusBoardCommand.Minecraft> minecraft, Consumer<String> warn, Runnable resync) {
        this.db = db;
        this.manager = manager;
        this.moduleCommands = moduleCommands;
        this.links = links;
        this.levels = levels;
        this.moderation = moderation;
        this.jda = jda;
        this.minecraft = minecraft;
        this.resync = resync;
        this.modules = new GuildModules(manager::isRunning, settings);
        for (CommunityModules.Def d : CommunityModules.ALL) modules.module(d.id(), d.name(), d.commands().toArray(new String[0]));
        for (CommunityModules.Def d : com.mcserver.discordbot.cross.CrossModules.ALL) modules.module(d.id(), d.name(), d.commands().toArray(new String[0]));
        // /link also belongs to the accounts module.
        modules.module(com.mcserver.discordbot.cross.CrossModules.ACCOUNTS, "Accounts", "link");
        modules.module("leveling", "Leveling", "rank", "leaderboard");
        modules.module("automod", "AutoMod", "automod");
        this.config = new GuildConfig(settings);
        this.audit = new DiscordAudit(db);
        this.interactions = new Interactions(modules, warn);
        this.tasks = new DiscordTasks(warn);
        this.suggestions = new SuggestionStore(db);
    }

    /** Lets the modules listen to Minecraft. Call before {@link #start()}. */
    public void plugin(Plugin owner) {
        this.plugin = owner;
    }

    /** Who is playing, for {@code /voice who}. Call before {@link #start()}. */
    public void playing(Supplier<List<String>> players) {
        this.playing = players;
    }

    /** What the bot is "playing"; read again every minute. Call before {@link #start()}. */
    public void activity(Supplier<String> text) {
        this.activity = text;
    }

    public GuildModules modules() { return modules; }

    public GuildConfig config() { return config; }

    public DiscordAudit audit() { return audit; }

    public Interactions interactions() { return interactions; }

    public DiscordTasks tasks() { return tasks; }

    /** Runs with every refresh of the status boards, so only while that feature is on. */
    public void onBoardTick(Runnable work) {
        boardTick = work;
    }

    /** The server stops: the status boards say so. */
    public List<java.util.concurrent.CompletableFuture<?>> statusOffline() {
        return statusBoard == null ? List.of() : statusBoard.offline();
    }

    /** The /event command, built by {@link #start()}; events in Minecraft update its cards. */
    public EventCommand events() { return events; }

    public SuggestionStore suggestions() { return suggestions; }

    /** The ticket desk used by {@code /ticket}; built once, with the shared support service. */
    public TicketDesk ticketDesk(SupportService support, Function<String, String> categoryId) {
        if (desk == null) desk = new TicketDesk(new TicketStore(db), support, config, modules, audit, categoryId);
        return desk;
    }

    /** Builds the commands and binds every module. Call after {@link #ticketDesk} and before the Discord modules start. */
    public BotCommand start() {
        if (desk == null) throw new IllegalStateException("ticketDesk must be built first");
        interactions.register(TicketDesk.KEY, TicketDesk.MODULE, desk);

        VerifyCommand verify = new VerifyCommand(modules, config, links, audit);
        interactions.register(VerifyCommand.KEY, "verify", verify);
        listeners.add(verify);
        bind("verify", null, verify);

        RoleMenuCommand roles = new RoleMenuCommand(new RoleMenuStore(db), audit);
        interactions.register(RoleMenuCommand.KEY, "rolemenus", roles);
        bind("rolemenus", null, roles);

        bind("profiles", null, new ProfileCommand(new ProfileStore(db), levels, links, g -> modules.isOn(g, "leveling")));

        CaseCommand cases = new CaseCommand(moderation, new CaseNotes(db), config, modules, audit);
        moderation.onCase(c -> cases.post(jda, c));
        bind("cases", null, cases);

        AntiRaidCommand antiraid = new AntiRaidCommand(config, modules, audit);
        listeners.add(antiraid);
        bind("antiraid", null, antiraid);

        LogsCommand logs = new LogsCommand(config, modules, audit, plugin == null ? line -> { } : line -> plugin.getLogger().info(line));
        audit.onRecord(e -> logs.auditPosted(jda, e));
        listeners.add(logs);
        // The Minecraft side of the log: a listener and a timer that live with the module. Absent without a plugin.
        ModuleLifecycle gameLog = null;
        if (plugin != null) {
            GameLog lines = new GameLog();
            gameLog = DiscordTasks.all(new ModuleLifecycle() {
                @Override public void enable() {
                    Bukkit.getPluginManager().registerEvents(lines, plugin);
                }

                @Override public void disable() {
                    HandlerList.unregisterAll(lines);
                    lines.discard();
                }
            }, tasks.repeating("Game log", 5, () -> logs.flushGame(jda, lines)));
        }
        bind("logs", gameLog, logs);

        bind("tickets", tasks.repeating("Ticket retention", 3600, desk::applyRetention), new TicketsCommand(desk, config, audit));

        GiveawayCommand giveaways = new GiveawayCommand(new GiveawayStore(db), config, modules, links, audit, jda);
        interactions.register(GiveawayCommand.KEY, GiveawayCommand.MODULE, giveaways);
        bind(GiveawayCommand.MODULE, tasks.repeating("Giveaways", 15, giveaways::tick), giveaways);

        bind("suggestions", null, new SuggestionCommand(suggestions, config, audit));

        StarboardCommand starboard = new StarboardCommand(db, config, modules, audit);
        listeners.add(starboard);
        bind("starboard", null, starboard);

        events = new EventCommand(new EventStore(db), config, modules, audit, jda);
        interactions.register(EventCommand.KEY, EventCommand.MODULE, events);
        bind(EventCommand.MODULE, tasks.repeating("Event reminders", 60, events::tick), events);

        ApplicationCommand apps = new ApplicationCommand(new ApplicationStore(db), config, audit, desk);
        interactions.register(ApplicationCommand.KEY, ApplicationCommand.MODULE, apps);
        bind(ApplicationCommand.MODULE, null, apps);

        VoiceCommand voice = new VoiceCommand(db, config, modules, audit, jda);
        listeners.add(voice);
        voice.playing(playing);
        bind(VoiceCommand.MODULE, tasks.repeating("Voice room cleanup", 300, voice::cleanup), voice);

        StatusBoardCommand status = new StatusBoardCommand(config, modules, audit, jda, minecraft);
        statusBoard = status;
        BotActivity playingNow = new BotActivity(jda, activity, minecraft);
        bind(StatusBoardCommand.MODULE, DiscordTasks.all(playingNow, tasks.repeating("Status boards", 60, () -> {
            status.tick();
            boardTick.run();
        }),
                tasks.repeating("Bot activity", 20, playingNow::tick)), status);

        listeners.add(0, interactions);
        return new ModulesCommand(modules, config, audit, resync);
    }

    private void bind(String moduleId, ModuleLifecycle task, BotCommand... commands) {
        moduleCommands.own(moduleId, commands);
        ModuleLifecycle owned = moduleCommands.lifecycle(moduleId);
        manager.bind(moduleId, task == null ? owned : DiscordTasks.all(owned, task));
    }

    /** The JDA listeners to add to the bot. */
    public List<Object> listeners() {
        return List.copyOf(listeners);
    }

    public void shutdown() {
        tasks.shutdown();
    }
}
