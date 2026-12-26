package com.mcserver.discordbot;

import com.mcserver.discordbot.bridge.BridgeEvent;
import com.mcserver.discordbot.bridge.BridgeSwitches;
import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.settings.ModuleLifecycle;
import org.bukkit.event.HandlerList;
import com.mcserver.discordbot.game.GameplayModule;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.doctor.Checkup;
import com.mcserver.discordbot.game.ops.Erasures;
import com.mcserver.discordbot.game.ops.RestoreStep;
import com.mcserver.discordbot.settings.ModuleCatalog;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.ModuleRegistry;
import com.mcserver.discordbot.settings.ModuleSide;
import com.mcserver.discordbot.settings.ModuleSettingsStore;
import com.mcserver.discordbot.settings.SettingsService;
import com.mcserver.discordbot.bridge.MinecraftBridgeListener;
import com.mcserver.discordbot.bridge.ServerNotice;
import com.mcserver.discordbot.bridge.ServerNoticeListener;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.ModuleCommands;
import com.mcserver.discordbot.commands.leveling.LeaderboardCommand;
import com.mcserver.discordbot.commands.leveling.RankCommand;
import com.mcserver.discordbot.commands.fun.AvatarCommand;
import com.mcserver.discordbot.commands.fun.BattleCommand;
import com.mcserver.discordbot.commands.fun.CoinflipCommand;
import com.mcserver.discordbot.commands.fun.DiceCommand;
import com.mcserver.discordbot.commands.fun.EightBallCommand;
import com.mcserver.discordbot.commands.fun.JokeCommand;
import com.mcserver.discordbot.commands.fun.MemeCommand;
import com.mcserver.discordbot.commands.fun.PingCommand;
import com.mcserver.discordbot.commands.fun.QuoteCommand;
import com.mcserver.discordbot.commands.fun.RpsCommand;
import com.mcserver.discordbot.commands.fun.ServerInfoCommand;
import com.mcserver.discordbot.commands.fun.ShipCommand;
import com.mcserver.discordbot.commands.fun.UserInfoCommand;
import com.mcserver.discordbot.commands.moderation.AnnounceCommand;
import com.mcserver.discordbot.commands.moderation.BanCommand;
import com.mcserver.discordbot.commands.moderation.ClearCommand;
import com.mcserver.discordbot.commands.moderation.ClearWarnsCommand;
import com.mcserver.discordbot.commands.moderation.KickCommand;
import com.mcserver.discordbot.commands.moderation.LockCommand;
import com.mcserver.discordbot.commands.moderation.LockdownCommand;
import com.mcserver.discordbot.commands.moderation.MassbanCommand;
import com.mcserver.discordbot.commands.moderation.ModLogsCommand;
import com.mcserver.discordbot.commands.moderation.MuteCommand;
import com.mcserver.discordbot.commands.moderation.NickCommand;
import com.mcserver.discordbot.commands.moderation.PurgeCommand;
import com.mcserver.discordbot.commands.moderation.RoleCommand;
import com.mcserver.discordbot.commands.moderation.SlowmodeCommand;
import com.mcserver.discordbot.commands.moderation.SoftbanCommand;
import com.mcserver.discordbot.commands.moderation.UnbanCommand;
import com.mcserver.discordbot.commands.moderation.UnlockCommand;
import com.mcserver.discordbot.commands.moderation.UnlockdownCommand;
import com.mcserver.discordbot.commands.moderation.UnmuteCommand;
import com.mcserver.discordbot.commands.moderation.WarnCommand;
import com.mcserver.discordbot.commands.moderation.WarningsCommand;
import com.mcserver.discordbot.commands.ticket.TicketCommand;
import com.mcserver.discordbot.commands.utility.RulesCommand;
import com.mcserver.discordbot.commands.utility.SupportCommand;
import com.mcserver.discordbot.support.RulesService;
import com.mcserver.discordbot.support.SettingsAccess;
import com.mcserver.discordbot.support.SupportAdmin;
import com.mcserver.discordbot.support.SupportService;
import com.mcserver.discordbot.support.SupportSettings;
import com.mcserver.discordbot.admin.AdminAuditStore;
import com.mcserver.discordbot.admin.AdminGuard;
import com.mcserver.discordbot.admin.AdminPermissions;
import com.mcserver.discordbot.admin.ConfirmManager;
import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.ServerControl;
import com.mcserver.discordbot.commands.server.McBanCommand;
import com.mcserver.discordbot.commands.server.McBanListCommand;
import com.mcserver.discordbot.commands.server.McKickCommand;
import com.mcserver.discordbot.commands.server.McUnbanCommand;
import com.mcserver.discordbot.commands.server.WorldCommand;
import com.mcserver.discordbot.commands.server.PlayerInfoCommand;
import com.mcserver.discordbot.commands.server.PlayersCommand;
import com.mcserver.discordbot.commands.server.SayCommand;
import com.mcserver.discordbot.commands.server.ServerCommand;
import com.mcserver.discordbot.commands.server.WhitelistCommand;
import com.mcserver.discordbot.commands.utility.AfkCommand;
import com.mcserver.discordbot.commands.utility.BridgeCommand;
import com.mcserver.discordbot.commands.utility.ChannelInfoCommand;
import com.mcserver.discordbot.commands.utility.HelpCommand;
import com.mcserver.discordbot.commands.utility.InviteCommand;
import com.mcserver.discordbot.commands.utility.PollCommand;
import com.mcserver.discordbot.commands.utility.RemindMeCommand;
import com.mcserver.discordbot.commands.utility.ReportCommand;
import com.mcserver.discordbot.commands.utility.RoleInfoCommand;
import com.mcserver.discordbot.commands.utility.StatsCommand;
import com.mcserver.discordbot.commands.utility.SuggestCommand;
import com.mcserver.discordbot.commands.utility.UptimeCommand;
import com.mcserver.discordbot.automod.AutoModCommand;
import com.mcserver.discordbot.automod.AutoModEngine;
import com.mcserver.discordbot.automod.AutoModListener;
import com.mcserver.discordbot.automod.AutoModStore;
import com.mcserver.discordbot.community.AutoRoleCommand;
import com.mcserver.discordbot.community.CommunitySettings;
import com.mcserver.discordbot.community.LinkedRoleCommand;
import com.mcserver.discordbot.community.MemberListener;
import com.mcserver.discordbot.community.WelcomeCommand;
import com.mcserver.discordbot.linking.DiscordConnectCommand;
import com.mcserver.discordbot.linking.DiscordUnlinkCommand;
import com.mcserver.discordbot.linking.LinkEffects;
import com.mcserver.discordbot.linking.LinkedRoleService;
import com.mcserver.discordbot.pvp.PvpCooldown;
import com.mcserver.discordbot.setup.FirstRunListener;
import com.mcserver.discordbot.setup.SetupCommand;
import com.mcserver.discordbot.setup.ServerCounter;
import com.mcserver.discordbot.setup.ServerQuestions;
import com.mcserver.discordbot.setup.SetupRunner;
import com.mcserver.discordbot.setup.SetupService;
import com.mcserver.discordbot.config.BukkitConfigSource;
import com.mcserver.discordbot.config.PluginConfig;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.linking.LinkPromptStore;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.linking.PlayerJoinListener;
import com.mcserver.discordbot.pvp.PvpListener;
import com.mcserver.discordbot.pvp.PvpStore;
import com.mcserver.discordbot.pvp.PvpToggleCommand;
import com.mcserver.discordbot.commands.linking.LinkCommand;
import com.mcserver.discordbot.commands.linking.PvpCommand;
import com.mcserver.discordbot.listeners.DiscordLinkListener;
import com.mcserver.discordbot.listeners.MessageListener;
import com.mcserver.discordbot.listeners.SlashCommandListener;
import com.mcserver.discordbot.listeners.SlashCommandRegistrationListener;
import com.mcserver.discordbot.util.AfkManager;
import com.mcserver.discordbot.util.LevelingStore;
import com.mcserver.discordbot.util.ModerationStore;
import com.mcserver.discordbot.util.ReminderManager;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.ChunkingFilter;
import net.dv8tion.jda.api.utils.MemberCachePolicy;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

public class DiscordBotPlugin extends JavaPlugin {

    private volatile JDA jda;
    private Database database;
    private ReminderManager reminderManager;
    private GameplayModule gameplay;
    private ModuleManager moduleManager;
    /** Kept so onDisable can post the stop notice before the modules stop. */
    private volatile ChatBridge bridgeForNotices;
    /** The locked channel that shows who is playing; told "Offline" before the bot stops. */
    private ServerCounter serverCounter;
    private com.mcserver.discordbot.bridge.ConsoleChannel consoleChannel;
    private SettingsService sharedSettings;
    private SlashCommandRegistrationListener slashRegistration;
    /** Discord community modules (tickets, giveaways, logs, ...). */
    private com.mcserver.discordbot.guild.CommunityWiring communityWiring;
    /** cross-platform modules (accounts, rank sync, remote controls, ...). Null when gameplay did not start. */
    private com.mcserver.discordbot.cross.CrossWiring crossWiring;
    /** Set at the start of onDisable so stopping the modules does not rewrite the slash commands on Discord. */
    private volatile boolean stopping;
    /** The live command set. Module commands come and go while the server runs, so it is a synchronized map. */
    private final Map<String, BotCommand> commands = Collections.synchronizedMap(new LinkedHashMap<>());

    @Override
    public void onEnable() {
        Plugin old = OldName.beside();
        if (old != null) {
            getLogger().severe("Cubora is on this server twice. Stop the server, delete plugins/" + OldName.fileOf(old) + " and start again. Your data comes along. Until then this one stays off.");
            return;
        }
        try {
            if (OldName.bringAlong(getDataFolder().toPath())) getLogger().info("The data from before the new name is now in plugins/Cubora.");
        } catch (IOException | RuntimeException e) {
            getLogger().severe("The data from before the new name could not be moved to plugins/Cubora, so Cubora does not start: " + e
                    + ". Make sure that no other program uses the plugins folder, then start again. Nothing is lost.");
            return;
        }
        getServer().getPluginManager().registerEvents(new OldName(), this);
        // A restore that staff confirmed goes first: it replaces the files that are read below.
        RestoreStep.Done restored = null;
        try {
            restored = RestoreStep.apply(getDataFolder().toPath(), Instant.now().getEpochSecond());
            if (restored != null) getLogger().warning("Backup " + restored.id() + " was restored. What was there before is in " + restored.aside() + ".");
        } catch (IOException | RuntimeException e) {
            getLogger().severe("The backup could not be restored, so everything stays as it was: " + e.getMessage());
        }
        saveDefaultConfig();
        reloadConfig();

        PluginConfig config = PluginConfig.from(new BukkitConfigSource(getConfig()), msg -> getLogger().warning(msg));

        try {
            database = Database.open(new File(getDataFolder(), "cubora.db"));
        } catch (RuntimeException e) {
            getLogger().severe("Could not open plugins/Cubora/cubora.db - Cubora will not start: " + e.getMessage());
            return;
        }

        ModeWorlds.keepNames(database);

        // One settings model for both halves: module switches and typed settings live in SettingsService.
        try {
            ModuleRegistry registry = ModuleCatalog.defaults();
            // Reads config.yml through getConfig() each time, so /cubora reload is seen.
            sharedSettings = new SettingsService(registry, new ModuleSettingsStore(database),
                    new BukkitConfigSource(this::getConfig), msg -> getLogger().warning(msg),
                    () -> Instant.now().getEpochSecond());
            sharedSettings.load();
            moduleManager = new ModuleManager(registry, sharedSettings, msg -> getLogger().warning(msg));
        } catch (RuntimeException e) {
            getLogger().severe("Shared settings failed to start - Cubora will not start: " + e.getMessage());
            e.printStackTrace();
            return;
        }

        // Before any module has loaded data about the people it deletes.
        try {
            AuditLog audit = new AuditLog(database);
            if (restored != null) audit.write(restored.by(), "backup.restored", restored.id(), "", Instant.now().getEpochSecond());
            Erasures.run(database, getDataFolder().toPath(), audit, sharedSettings.isModuleEnabled("privacy"), restored, Instant.now().getEpochSecond(), getLogger()::info);
        } catch (IOException | RuntimeException e) {
            getLogger().severe("Approved data deletions could not be carried out and will be tried again at the next start: " + e.getMessage());
        }

        // The Minecraft-side gameplay needs only the database, so it runs with or without a Discord token.
        try {
            gameplay = new GameplayModule(this, database, !config.hasToken(), sharedSettings, moduleManager);
            gameplay.enable();
            moduleManager.start(ModuleSide.MINECRAFT);
        } catch (RuntimeException e) {
            getLogger().severe("Gameplay systems failed to start: " + e.getMessage());
            e.printStackTrace();
        }

        if (!config.hasToken()) {
            getLogger().severe("No Discord bot token set in config.yml or in the environment variable CUBORA_TOKEN - the Discord bot will not start (gameplay features still work).");
            return;
        }

        ModerationStore moderationStore = new ModerationStore(database);
        LevelingStore levelingStore = new LevelingStore(database);
        LinkStore linkStore = new LinkStore(database);
        LinkPromptStore linkPromptStore = new LinkPromptStore(database);
        SettingsStore settingsStore = new SettingsStore(database);
        PvpStore pvpStore = new PvpStore(database, config.pvpDefaultEnabled());
        PvpCooldown pvpCooldown = new PvpCooldown(config.pvpToggleCooldownSeconds());
        ServerBridge serverBridge = new ServerBridge(this);
        ServerControl serverControl = new ServerControl(this);
        ConfirmManager confirmManager = new ConfirmManager();
        AdminGuard adminGuard = new AdminGuard(this,
                new AdminPermissions(config.helperRoleIds(), config.adminRoleIds(), config.ownerUserIds()),
                linkStore, new AdminAuditStore(database), settingsStore.resolver("log-channel-id", config::logChannelId));
        getServer().getPluginManager().registerEvents(new PlayerJoinListener(this, linkStore, linkPromptStore, () -> jda, config.promptOnJoin()), this);
        getServer().getPluginManager().registerEvents(new PvpListener(pvpStore, pvpCooldown, config.pvpActionBar()), this);
        for (org.bukkit.entity.Player online : getServer().getOnlinePlayers()) {
            pvpStore.loadAsync(online.getUniqueId());
        }
        if (getCommand("pvp") != null) {
            getCommand("pvp").setExecutor(new PvpToggleCommand(pvpStore, pvpCooldown));
        }
        LinkedRoleService linkedRoles = new LinkedRoleService(() -> jda, settingsStore.resolver("linked.role-id", config::linkedRoleId));
        LinkEffects linkEffects = new LinkEffects(() -> jda, linkStore, linkedRoles, config.linkedSkinRender());
        DiscordConnectCommand connectCommand = new DiscordConnectCommand(this, linkStore, linkPromptStore, linkEffects);
        if (getCommand("link") != null) getCommand("link").setExecutor(connectCommand);
        if (getCommand("unlink") != null) {
            getCommand("unlink").setExecutor(new DiscordUnlinkCommand(this, linkStore, linkEffects));
        }
        AfkManager afkManager = new AfkManager();
        reminderManager = new ReminderManager();
        // A channel chosen with /bridge (stored in the database) wins over config.yml. One quick row read at startup.
        String bridgeChannel = ChatBridge.resolveChannels(settingsStore.findAll(ChatBridge.SETTING_KEY), config.bridgeChannelId());
        ChatBridge chatBridge = new ChatBridge(this, bridgeChannel,
                new BridgeSwitches(() -> moduleManager.isRunning(BridgeEvent.MODULE), sharedSettings::getBoolean), config.playerHeads());
        bridgeForNotices = chatBridge;
        new com.mcserver.discordbot.linking.SkinWatch(this).start();

        CommunitySettings community = new CommunitySettings(settingsStore);
        MemberListener memberListener = new MemberListener(community, linkStore, linkedRoles, msg -> getLogger().warning(msg));
        memberListener.background(new File(getDataFolder(), "welcome/background.png"));
        AutoModStore autoModStore = new AutoModStore(settingsStore);
        AutoModListener autoMod = new AutoModListener(autoModStore, new AutoModEngine(), moderationStore,
                settingsStore.resolver("log-channel-id", config::logChannelId), msg -> getLogger().warning(msg));
        SetupService setupService = new SetupService(settingsStore, community, chatBridge, config::linkedRoleId);

        slashRegistration = new SlashCommandRegistrationListener(commands, getLogger());
        // Leveling and AutoMod are modules: their commands are in the live map only while the module is on.
        ModuleCommands moduleCommands = new ModuleCommands(commands, name -> !config.isDisabled(name), this::syncSlashCommands);
        communityWiring = new com.mcserver.discordbot.guild.CommunityWiring(database, new com.mcserver.discordbot.support.SettingsAccess() {
                    @Override public String get(String guildId, String key) { return settingsStore.get(guildId, key); }
                    @Override public void set(String guildId, String key, String value) { settingsStore.set(guildId, key, value); }
                    @Override public void remove(String guildId, String key) { settingsStore.remove(guildId, key); }
                }, moduleManager, moduleCommands, linkStore, levelingStore, moderationStore, () -> jda,
                () -> serverBridge.callSyncBlocking(() -> new com.mcserver.discordbot.guild.status.StatusBoardCommand.Minecraft(
                        Bukkit.getOnlinePlayers().size(), Bukkit.getMaxPlayers(), ServerNotice.shortVersion(Bukkit.getBukkitVersion()))),
                msg -> getLogger().warning(msg), this::syncSlashCommands);
        communityWiring.plugin(this);
        communityWiring.activity(() -> sharedSettings.getBoolean("statusboard.presence") ? sharedSettings.get("statusboard.activity") : "");
        communityWiring.playing(() -> serverBridge.callSyncBlocking(() -> Bukkit.getOnlinePlayers().stream()
                // Vanished staff stay hidden.
                .filter(p -> gameplay == null || gameplay.services() == null || !gameplay.services().staff().isVanished(p.getUniqueId()))
                .map(org.bukkit.entity.Player::getName).sorted(String.CASE_INSENSITIVE_ORDER).toList()));
        // The old ticket staff role in config.yml still counts as a staff role for every community module.
        communityWiring.config().fallback(com.mcserver.discordbot.guild.Staff.LEGACY_TICKET_ROLE, config::ticketStaffRoleId);
        com.mcserver.discordbot.guild.GuildModules guildModules = communityWiring.modules();
        SetupRunner setupRunner = SetupRunner.create(new File(getDataFolder(), "themes"), setupService, settingsStore,
                new RulesService(communityWiring.config().store()), communityWiring.audit(), g -> guildModules.isOn(g, "tickets"),
                ServerNotice.shortVersion(Bukkit.getBukkitVersion()), getDescription().getWebsite(), msg -> getLogger().warning(msg));
        SetupCommand setupCommand = new SetupCommand(setupRunner, config.ownerUserIds());
        serverCounter = new ServerCounter(() -> jda, setupService, g -> guildModules.isOn(g, "statusboard"),
                () -> serverBridge.callSyncBlocking(() -> new ServerCounter.Now(
                        // Vanished staff are not counted, as in /players.
                        (int) Bukkit.getOnlinePlayers().stream()
                                .filter(p -> gameplay == null || gameplay.services() == null || !gameplay.services().staff().isVanished(p.getUniqueId()))
                                .count(),
                        Bukkit.getMaxPlayers(), ServerNotice.shortVersion(Bukkit.getBukkitVersion()))),
                msg -> getLogger().warning(msg));
        communityWiring.onBoardTick(serverCounter::tick);
        slashRegistration.setFilter(guildModules::commandAllowed);
        registerCommands(config, settingsStore, moderationStore, levelingStore, linkStore, pvpStore, afkManager, reminderManager, chatBridge,
                adminGuard, serverBridge, serverControl, confirmManager, linkEffects, linkedRoles, community, memberListener,
                autoModStore, setupCommand, pvpCooldown, moduleCommands, communityWiring);
        moduleManager.bind("leveling", moduleCommands.lifecycle("leveling"));
        moduleManager.bind("automod", moduleCommands.lifecycle("automod"));
        // Off = no Bukkit listener. /bridge stays, so the channel can still be seen and set.
        MinecraftBridgeListener bridgeListener = new MinecraftBridgeListener(chatBridge);
        consoleChannel = new com.mcserver.discordbot.bridge.ConsoleChannel(() -> jda,
                () -> sharedSettings.get(com.mcserver.discordbot.bridge.ConsoleChannel.SETTING), settingsStore,
                g -> com.mcserver.discordbot.guild.Staff.staffRoleIds(g, communityWiring.config()),
                g -> {
                    var staff = setupService.made(g).items().get("staff");
                    return staff == null ? "" : staff.id();
                },
                java.util.Arrays.asList(config.token()), msg -> getLogger().warning(msg));
        ModuleLifecycle chat = new ModuleLifecycle() {
            @Override public void enable() {
                Bukkit.getPluginManager().registerEvents(bridgeListener, DiscordBotPlugin.this);
            }
            @Override public void disable() {
                HandlerList.unregisterAll(bridgeListener);
            }
        };
        moduleManager.bind(BridgeEvent.MODULE, com.mcserver.discordbot.guild.DiscordTasks.all(chat, consoleChannel,
                communityWiring.tasks().repeating("Console channel", 2, consoleChannel::tick)));
        moduleManager.start(ModuleSide.DISCORD);

        try {
            JDABuilder builder = JDABuilder.createLight(config.token(),
                            GatewayIntent.GUILD_MESSAGES,
                            GatewayIntent.MESSAGE_CONTENT,
                            GatewayIntent.GUILD_MEMBERS,
                            GatewayIntent.DIRECT_MESSAGES,
                            // starboard reactions, voice rooms and voice logs, ban logs.
                            GatewayIntent.GUILD_MESSAGE_REACTIONS,
                            GatewayIntent.GUILD_VOICE_STATES,
                            GatewayIntent.GUILD_MODERATION)
                    .enableCache(net.dv8tion.jda.api.utils.cache.CacheFlag.VOICE_STATE)
                    // Everything the bot writes passes here once, where it gets the server's language.
                    .setHttpClientBuilder(net.dv8tion.jda.internal.utils.IOUtil.newHttpClientBuilder()
                            .addInterceptor(new com.mcserver.discordbot.game.lang.DiscordWords()))
                    .setMemberCachePolicy(MemberCachePolicy.ALL)
                    // Discord only sends the bot itself when it connects. Without this, everyone who has not written
                    // since the last start is unknown, and giveaways, tickets and applications skip them.
                    .setChunkingFilter(ChunkingFilter.ALL)
                    .addEventListeners(
                            new MessageListener(commands, config.prefix(), config.prefixCommands(),
                                    g -> guildModules.isOn(g, "leveling"),
                                    afkManager, levelingStore, chatBridge, linkStore,
                                    () -> sharedSettings.getInt("leveling.xp-per-message"),
                                    () -> sharedSettings.getInt("leveling.cooldown-seconds"),
                                    autoMod, g -> guildModules.isOn(g, "automod")),
                            // Text built here, on the main thread, because it reads Bukkit.
                            new ServerNoticeListener(chatBridge, ServerNotice.started(
                                    ServerNotice.shortVersion(Bukkit.getBukkitVersion()), Bukkit.getMaxPlayers())),
                            new DiscordLinkListener(linkStore, linkEffects),
                            memberListener,
                            setupCommand,
                            new ServerQuestions(setupService, ServerNotice.shortVersion(Bukkit.getBukkitVersion())),
                            new SlashCommandListener(commands, guildModules::commandAllowed),
                            slashRegistration,
                            confirmManager);
            builder.addEventListeners(communityWiring.listeners().toArray());
            if (crossWiring != null) builder.addEventListeners(crossWiring.listeners().toArray());
            builder.addEventListeners(new FirstRunListener(settingsStore, setupRunner, config.firstRunDm(), msg -> getLogger().warning(msg)));
            // The status board's own timer starts before the bot is connected and would come a minute later.
            builder.addEventListeners(new net.dv8tion.jda.api.hooks.ListenerAdapter() {
                @Override public void onReady(net.dv8tion.jda.api.events.session.ReadyEvent event) {
                    if (moduleManager.isRunning("statusboard")) communityWiring.tasks().later(3, serverCounter::tick);
                }
            });
            jda = builder.build();
            if (gameplay != null && gameplay.services() != null) gameplay.services().doctor().bot(this::botState);
            chatBridge.setJda(jda);
            getLogger().info("Discord bot connecting...");
        } catch (Exception e) {
            getLogger().severe("Failed to start Discord bot: " + e.getMessage());
            return;
        }

        if (!chatBridge.isEnabled()) {
            getLogger().info("No bridge channel set (bridge.channel-id in config.yml, or /bridge in Discord) - chat bridge is off for now.");
        }
    }

    @Override
    public void onDisable() {
        // Modules stop first (stats are flushed, open trades return their items), then the teleport core.
        stopping = true;
        // First, while the bridge module is still running: the module stop below would switch the notice off.
        postStopNotice();
        if (serverCounter != null) serverCounter.offline(communityWiring == null ? java.util.List.of() : communityWiring.statusOffline());
        if (consoleChannel != null) consoleChannel.flush();
        if (moduleManager != null) {
            moduleManager.shutdown();
        }
        if (gameplay != null) {
            gameplay.disable();
        }
        if (jda != null) {
            jda.shutdownNow();
        }
        if (reminderManager != null) {
            reminderManager.shutdown();
        }
        if (communityWiring != null) {
            communityWiring.shutdown();
        }
        if (crossWiring != null) {
            crossWiring.shutdown();
        }
        if (database != null) {
            database.close();
        }
    }

    private Checkup.Bot botState() {
        JDA now = jda;
        if (now == null || now.getStatus() != JDA.Status.CONNECTED) return Checkup.Bot.CONNECTING;
        return now.getGuilds().isEmpty() ? Checkup.Bot.NO_SERVER : Checkup.Bot.CONNECTED;
    }

    /** Waits at most 3 s for Discord, so a slow or missing connection never holds up the shutdown. */
    private void postStopNotice() {
        ChatBridge b = bridgeForNotices;
        if (b == null || jda == null || !b.relays(BridgeEvent.SERVER)) return;
        long uptimeSeconds = ManagementFactory.getRuntimeMXBean().getUptime() / 1000;
        b.sendNoticeAndWait(ServerNotice.stopped(uptimeSeconds), false, 3000);
    }

    /**
     * Re-registers the slash commands after a module added or removed some. Does nothing before the bot is connected
     * (the ready event registers the live set then) or while the plugin is stopping.
     */
    private void syncSlashCommands() {
        JDA current = jda;
        if (stopping || current == null || slashRegistration == null || current.getStatus() != JDA.Status.CONNECTED) return;
        slashRegistration.syncAll(current);
    }

    /** Registers a command unless it is listed in {@code disabled-commands}. */
    private void register(PluginConfig config, BotCommand command) {
        if (config.isDisabled(command.getName())) return;
        commands.put(command.getName(), command);
    }

    private void registerCommands(PluginConfig config, SettingsStore settings, ModerationStore moderationStore,
                                   LevelingStore levelingStore, LinkStore linkStore, PvpStore pvpStore, AfkManager afkManager,
                                   ReminderManager reminderManager, ChatBridge chatBridge,
                                   AdminGuard adminGuard, ServerBridge serverBridge, ServerControl serverControl,
                                   ConfirmManager confirmManager, LinkEffects linkEffects, LinkedRoleService linkedRoles,
                                   CommunitySettings community, MemberListener memberListener,
                                   AutoModStore autoModStore, SetupCommand setupCommand, PvpCooldown pvpCooldown,
                                   ModuleCommands moduleCommands, com.mcserver.discordbot.guild.CommunityWiring communityWiring) {
        // Settings (set at runtime) win over config.yml; both are looked up per call so changes apply without a restart.
        Function<String, String> reportChannel = settings.resolver("report-channel-id", config::reportChannelId);
        Function<String, String> ticketCategory = settings.resolver("ticket-category-id", config::ticketCategoryId);
        // One service for suggestions, reports and tickets, so their cooldowns are shared between the prefix and slash forms.
        SupportSettings supportSettings = new SupportSettings(settings::get);
        SupportService support = new SupportService(supportSettings);
        // One ticket desk for /ticket and the ticket panels, so a ticket behaves the same however it was opened.
        com.mcserver.discordbot.guild.tickets.TicketDesk ticketDesk = communityWiring.ticketDesk(support, ticketCategory);
        SettingsAccess supportAccess = new SettingsAccess() {
            @Override public String get(String guildId, String key) { return settings.get(guildId, key); }
            @Override public void set(String guildId, String key, String value) { settings.set(guildId, key, value); }
            @Override public void remove(String guildId, String key) { settings.remove(guildId, key); }
        };

        // Moderation
        com.mcserver.discordbot.modcmd.LockRegistry lockRegistry = new com.mcserver.discordbot.modcmd.LockRegistry(supportAccess);
        register(config, new KickCommand(moderationStore));
        register(config, new BanCommand(moderationStore));
        register(config, new UnbanCommand(moderationStore));
        register(config, new MuteCommand(moderationStore));
        register(config, new UnmuteCommand(moderationStore));
        register(config, new SoftbanCommand(moderationStore));
        register(config, new MassbanCommand(moderationStore));
        register(config, new WarnCommand(moderationStore));
        register(config, new WarningsCommand(moderationStore));
        register(config, new ClearWarnsCommand(moderationStore));
        register(config, new ModLogsCommand(moderationStore));
        register(config, new ClearCommand());
        register(config, new PurgeCommand());
        register(config, new LockCommand(lockRegistry));
        register(config, new UnlockCommand(lockRegistry));
        register(config, new LockdownCommand(lockRegistry));
        register(config, new UnlockdownCommand(lockRegistry));
        register(config, new SlowmodeCommand());
        register(config, new NickCommand());
        register(config, new RoleCommand());
        register(config, new AnnounceCommand());

        // Utility
        register(config, new UptimeCommand(Instant.now()));
        register(config, new RoleInfoCommand());
        register(config, new ChannelInfoCommand());
        register(config, new InviteCommand());
        register(config, new PollCommand());
        register(config, new RemindMeCommand(reminderManager));
        register(config, new SuggestCommand(support, communityWiring.suggestions()));
        register(config, new ReportCommand(reportChannel, support));
        register(config, new RulesCommand(new RulesService(supportAccess)));
        register(config, new SupportCommand(new SupportAdmin(supportAccess, supportSettings)));
        register(config, new AfkCommand(afkManager));
        register(config, new BridgeCommand(settings, chatBridge, sharedSettings));
        register(config, new PvpCommand(linkStore, pvpStore, pvpCooldown));
        register(config, new StatsCommand(linkStore));
        register(config, new TicketCommand(ticketDesk));

        // Community: welcome/goodbye, autorole, Linked role, automod and the setup wizard (all need Manage Server or Administrator)
        register(config, new WelcomeCommand(CommunitySettings.WELCOME, community, memberListener));
        register(config, new WelcomeCommand(CommunitySettings.GOODBYE, community, memberListener));
        register(config, new AutoRoleCommand(community));
        register(config, new LinkedRoleCommand(settings, linkedRoles, linkStore));
        moduleCommands.own("automod", new AutoModCommand(autoModStore));
        register(config, setupCommand);

        // Server administration (tiers from config.yml "server-admin"; Discord Administrators count as tier 2)
        register(config, new ServerCommand(adminGuard, serverBridge, serverControl, confirmManager));
        register(config, new PlayersCommand(adminGuard, serverBridge, linkStore));
        register(config, new PlayerInfoCommand(adminGuard, serverBridge, linkStore));
        register(config, new SayCommand(adminGuard, chatBridge, linkStore));
        register(config, new WhitelistCommand(adminGuard, serverBridge, linkStore));
        register(config, new McKickCommand(adminGuard, serverBridge));
        register(config, new McBanCommand(adminGuard, serverBridge, linkStore, confirmManager));
        register(config, new McUnbanCommand(adminGuard, serverBridge, linkStore));
        register(config, new McBanListCommand(adminGuard, serverBridge));
        register(config, new WorldCommand(adminGuard, serverBridge));

        // Leveling: the module registers /rank and /leaderboard while it is on (see DiscordBotPlugin.onEnable)
        moduleCommands.own("leveling", new RankCommand(levelingStore, linkStore), new LeaderboardCommand(levelingStore));

        // Fun
        register(config, new PingCommand());
        register(config, new EightBallCommand());
        register(config, new CoinflipCommand());
        register(config, new DiceCommand());
        register(config, new AvatarCommand());
        register(config, new UserInfoCommand());
        register(config, new ServerInfoCommand());
        register(config, new RpsCommand());
        register(config, new JokeCommand());
        register(config, new QuoteCommand());
        register(config, new MemeCommand());
        register(config, new ShipCommand());
        register(config, new BattleCommand());

        // community modules: each module adds its commands while it runs; /modules is always there.
        register(config, communityWiring.start());

        // cross-platform modules use the gameplay services, so they need gameplay to have started.
        LinkCommand link = new LinkCommand(linkStore, linkEffects);
        com.mcserver.discordbot.game.GameplayModule.Services game = gameplay == null ? null : gameplay.services();
        if (game == null) {
            getLogger().warning("Gameplay did not start, so the cross-platform Discord modules are unavailable; linking still works.");
            register(config, link);
        } else {
            com.mcserver.discordbot.cross.CrossContext cross = new com.mcserver.discordbot.cross.CrossContext(this, database, game,
                    linkStore, linkEffects, adminGuard, serverBridge, moduleManager, communityWiring.modules(), communityWiring.config(),
                    communityWiring.audit(), communityWiring.tasks(), () -> jda, msg -> getLogger().warning(msg));
            gameplay.discordSettings(new com.mcserver.discordbot.cross.DiscordSettings(cross, settings, chatBridge, autoModStore, this::syncSlashCommands, setupCommand.runner()));
            crossWiring = new com.mcserver.discordbot.cross.CrossWiring(cross, moduleCommands, communityWiring.interactions(), moderationStore);
            crossWiring.start(gameplay, communityWiring.events(), link, config.prefix(),
                    name -> config.prefixCommands() && commands.containsKey(name));
        }

        // Help lists whatever ended up registered, and shows the prefix people can actually use.
        String helpPrefix = config.prefixCommands() ? config.prefix() : "/";
        register(config, new HelpCommand(commands, helpPrefix));
    }
}
