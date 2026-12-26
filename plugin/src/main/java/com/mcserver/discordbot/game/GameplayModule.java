package com.mcserver.discordbot.game;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.ops.LoadReport;
import com.mcserver.discordbot.game.announce.AnnounceCommand;
import com.mcserver.discordbot.game.announce.AnnounceRuntime;
import com.mcserver.discordbot.game.announce.AnnounceService;
import com.mcserver.discordbot.game.economy.EconomyCommands;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.economy.EconomyStore;
import com.mcserver.discordbot.game.gui.ChatPrompt;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.protect.ProtectCommand;
import com.mcserver.discordbot.game.protect.ProtectListener;
import com.mcserver.discordbot.game.protect.ProtectRuntime;
import com.mcserver.discordbot.game.protect.ProtectService;
import com.mcserver.discordbot.game.help.HelpMenuCommand;
import com.mcserver.discordbot.game.settings.SettingsCommand;
import com.mcserver.discordbot.game.setup.SetupCommand;
import com.mcserver.discordbot.game.setup.SetupMenus;
import com.mcserver.discordbot.game.settings.SettingsMenus;
import com.mcserver.discordbot.game.home.HomeCommands;
import com.mcserver.discordbot.game.home.HomeStore;
import com.mcserver.discordbot.game.kit.KitCommands;
import com.mcserver.discordbot.game.kit.KitManager;
import com.mcserver.discordbot.game.kit.KitResetCommand;
import com.mcserver.discordbot.game.kit.KitService;
import com.mcserver.discordbot.game.kit.KitStore;
import com.mcserver.discordbot.game.log.ActivityCommand;
import com.mcserver.discordbot.game.log.LogListener;
import com.mcserver.discordbot.game.log.LogRuntime;
import com.mcserver.discordbot.game.log.LogService;
import com.mcserver.discordbot.game.log.LogStore;
import com.mcserver.discordbot.game.mod.ModCommands;
import com.mcserver.discordbot.game.mod.ModListener;
import com.mcserver.discordbot.game.mod.ModService;
import com.mcserver.discordbot.game.mod.ModStore;
import com.mcserver.discordbot.game.rank.RankCommand;
import com.mcserver.discordbot.game.rank.RankManager;
import com.mcserver.discordbot.game.stats.StatsCommands;
import com.mcserver.discordbot.game.stats.StatsStore;
import com.mcserver.discordbot.game.stats.StatsTracker;
import com.mcserver.discordbot.game.teleport.RtpService;
import com.mcserver.discordbot.game.teleport.TeleportCommands;
import com.mcserver.discordbot.game.teleport.TeleportService;
import com.mcserver.discordbot.game.teleport.TpaService;
import com.mcserver.discordbot.game.teleport.WarpSpawnCommands;
import com.mcserver.discordbot.game.teleport.WarpStore;
import com.mcserver.discordbot.game.trade.TradeCommand;
import com.mcserver.discordbot.game.trade.TradeManager;
import com.mcserver.discordbot.game.admin.AdminUtilCommands;
import com.mcserver.discordbot.game.audit.AuditCommand;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.blocklog.BlockLogModule;
import com.mcserver.discordbot.game.blocklog.BlockLogStore;
import com.mcserver.discordbot.game.chat.ChatFilterListener;
import com.mcserver.discordbot.game.chat.ChatModule;
import com.mcserver.discordbot.game.chat.VisualsListener;
import com.mcserver.discordbot.game.claim.ClaimModule;
import com.mcserver.discordbot.game.claim.ClaimStore;
import com.mcserver.discordbot.game.clan.ClanStore;
import com.mcserver.discordbot.game.clan.ClansModule;
import com.mcserver.discordbot.game.mail.MailCommand;
import com.mcserver.discordbot.game.mail.MailStore;
import com.mcserver.discordbot.game.faction.FactionStore;
import com.mcserver.discordbot.game.faction.FactionsModule;
import com.mcserver.discordbot.game.island.IslandStore;
import com.mcserver.discordbot.game.island.IslandsModule;
import com.mcserver.discordbot.game.mine.MineStore;
import com.mcserver.discordbot.game.mine.MinesModule;
import com.mcserver.discordbot.game.mode.BlastGuard;
import com.mcserver.discordbot.game.mode.CreativeKeeper;
import com.mcserver.discordbot.game.mode.EliminationGuard;
import com.mcserver.discordbot.game.mode.HardcoreModule;
import com.mcserver.discordbot.game.mode.HeartsModule;
import com.mcserver.discordbot.game.mode.LifeStore;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.mode.WorldRulesModule;
import com.mcserver.discordbot.game.plot.PlotStore;
import com.mcserver.discordbot.game.plot.PlotsModule;
import com.mcserver.discordbot.game.profile.ProfileCommand;
import com.mcserver.discordbot.game.roleplay.RoleplayModule;
import com.mcserver.discordbot.game.roleplay.RoleplayStore;
import com.mcserver.discordbot.game.mod.AppealCommands;
import com.mcserver.discordbot.game.mod.AppealStore;
import com.mcserver.discordbot.game.mod.SanctionCommands;
import com.mcserver.discordbot.game.mod.SanctionStore;
import com.mcserver.discordbot.game.report.ReportCommands;
import com.mcserver.discordbot.game.report.ReportStore;
import com.mcserver.discordbot.game.social.SocialModule;
import com.mcserver.discordbot.game.social.SocialStore;
import com.mcserver.discordbot.game.staff.StaffModule;
import com.mcserver.discordbot.game.staff.WhitelistStore;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.worlds.FrontDoor;
import com.mcserver.discordbot.game.worlds.WorldKeeper;
import com.mcserver.discordbot.game.worlds.WorldStore;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import com.mcserver.discordbot.settings.CommandOwners;
import com.mcserver.discordbot.settings.ModuleLifecycle;
import com.mcserver.discordbot.settings.MinecraftSetup;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.ProfileService;
import com.mcserver.discordbot.settings.ProfileStore;
import com.mcserver.discordbot.settings.SettingsAdmin;
import com.mcserver.discordbot.settings.SettingsService;
import com.mcserver.discordbot.settings.SetupStateStore;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Locale;

/**
 * Cubora's Minecraft-side gameplay: homes, warps, spawn, teleport requests, /back, /rtp, economy, trading,
 * kits, player statistics, staff mutes, an activity log, announcements and spawn protection. It needs only the database - no Discord token - so a server can use it on its own.
 * Each feature has an {@code enabled} switch under {@code gameplay:} in config.yml.
 */
public final class GameplayModule {

    private final JavaPlugin plugin;
    private final Database db;
    private GameConfig config;
    private TeleportService teleports;
    private TpaService tpa;
    private RtpService rtp;
    private TradeManager trades;
    private StatsTracker tracker;
    private KitManager kits;
    private RankManager ranks;
    private LogRuntime activityRuntime;
    private AnnounceRuntime announceRuntime;
    private ProtectRuntime protectRuntime;
    private CommandGate commandGate;
    private com.mcserver.discordbot.game.jobs.JobsModule jobs;
    private com.mcserver.discordbot.game.quests.QuestsModule quests;
    private IslandsModule islands;
    private MinesModule mines;
    private WorldsModule worlds;
    private java.util.function.Predicate<Player> hunts = p -> false;
    private com.mcserver.discordbot.game.custom.CustomWiring custom;
    private com.mcserver.discordbot.game.ops.OpsWiring ops;
    /** What other plugins add. Without them it answers with nothing. */
    private final com.mcserver.discordbot.game.hook.Outside outside = new com.mcserver.discordbot.game.hook.Outside();
    private com.mcserver.discordbot.game.lang.LanguageModule language;
    private com.mcserver.discordbot.game.doctor.Doctor doctor;

    /** What the cross-platform modules (Discord side) use of the gameplay systems. Null until {@link #enable} finished. */
    private Services services;
    /** Null until the Discord half has started. */
    private volatile com.mcserver.discordbot.cross.DiscordSettings discordSettings;

    public record Services(GameConfig config, SettingsService settings, EconomyService economy, RankManager ranks, ModService mod,
                           SanctionStore sanctions, com.mcserver.discordbot.game.mod.AppealDesk appeals, AuditLog audit,
                           PlayerDirectory directory, StatsStore stats, StaffModule staff, WhitelistStore whitelist, ClansModule clans,
                           com.mcserver.discordbot.game.gameevent.EventsModule gameEvents,
                           com.mcserver.discordbot.game.custom.CustomWiring custom,
                           com.mcserver.discordbot.game.ops.OpsWiring ops,
                           com.mcserver.discordbot.game.api.ApiModule api,
                           com.mcserver.discordbot.game.doctor.Doctor doctor,
                           SettingsAdmin settingsAdmin, WorldsModule worlds,
                           com.mcserver.discordbot.game.mainrules.MainRulesModule mainRules) { }

    private final boolean recordNames;
    private final SettingsService settings;
    private final ModuleManager modules;

    /**
     * @param recordNames true when the Discord side is not running (no token), so nothing else keeps the
     *                    {@code players} name table up to date - /pay, /seen and /baltop need it for offline players.
     */
    public GameplayModule(JavaPlugin plugin, Database db, boolean recordNames, SettingsService settings, ModuleManager modules) {
        this.plugin = plugin;
        this.db = db;
        this.recordNames = recordNames;
        this.settings = settings;
        this.modules = modules;
    }

    public void enable() {
        config = new GameConfig(plugin, settings);
        PlayerDirectory directory = new PlayerDirectory(db);

        plugin.getServer().getPluginManager().registerEvents(new MenuManager(), plugin);
        plugin.getServer().getPluginManager().registerEvents(new ChatPrompt(plugin), plugin);
        CommandOwners commandOwners = new CommandOwners(settings.registry(), plugin.getName());
        commandGate = new CommandGate(plugin, commandOwners, modules);
        commandGate.shortList(() -> plugin.getConfig().getBoolean("gameplay.short-command-list", true));
        commandGate.worldRules((world, moduleId) -> config.moduleOffInWorld(world, moduleId));
        plugin.getServer().getPluginManager().registerEvents(commandGate, plugin);
        AuditLog audit = new AuditLog(db);
        if (recordNames) plugin.getServer().getPluginManager().registerEvents(new NameRecorder(), plugin);

        // Ranks: limit overrides read by homes, teleports and /rtp. Not a module: no ranks loaded = no change.
        ranks = new RankManager(plugin);
        ranks.groups(outside::groups);
        com.mcserver.discordbot.game.group.Clickable.typing(outside::mustType);
        ranks.reload();

        // Teleport core
        teleports = new TeleportService(plugin, config, ranks);
        plugin.getServer().getPluginManager().registerEvents(teleports, plugin);
        tpa = new TpaService(plugin, config, teleports);
        plugin.getServer().getPluginManager().registerEvents(tpa, plugin);
        modules.bind("tpa", lifecycle(() -> { }, () -> tpa.shutdown()));

        // Economy
        EconomyStore economyStore = new EconomyStore(db);
        EconomyService economy = new EconomyService(plugin, db, config, economyStore);
        modules.bind("economy", listenerModule("economy", economy, () -> economy.loadOnline(Bukkit.getOnlinePlayers()), economy::unloadAll));
        EconomyCommands economyCommands = new EconomyCommands(plugin, db, config, economy, directory);
        for (String name : List.of("balance", "pay", "baltop", "eco", "transactions", "ecolog")) bind(name, "economy", economyCommands);

        rtp = new RtpService(plugin, config, teleports, economy, ranks, outside); // charges only while the economy module is on
        modules.bind("rtp", lifecycle(() -> { }, () -> rtp.shutdown()));

        // Homes
        HomeStore homes = new HomeStore(db);
        modules.bind("homes", listenerModule("homes", new HomeLifecycle(homes),
                () -> { for (Player online : Bukkit.getOnlinePlayers()) homes.loadAsync(online.getUniqueId()); },
                () -> { for (Player online : Bukkit.getOnlinePlayers()) homes.unload(online.getUniqueId()); }));
        HomeCommands homeCommands = new HomeCommands(config, homes, teleports, ranks);
        for (String name : List.of("sethome", "home", "homes", "delhome", "renamehome")) bind(name, "homes", homeCommands);
        bind("ranks", null, new RankCommand(config, ranks, homeCommands::limitFor));

        // Warps and spawn
        WarpStore warps = new WarpStore(db);
        warps.load();
        WarpSpawnCommands warpCommands = new WarpSpawnCommands(plugin, config, warps, teleports);
        plugin.getServer().getPluginManager().registerEvents(warpCommands, plugin);
        // Command and join/respawn handlers check the switches live, so these two need no start or stop work.
        modules.bind("warps", lifecycle(() -> { }, () -> { }));
        modules.bind("spawn", lifecycle(() -> { }, () -> { }));
        for (String name : List.of("warp", "warps", "setwarp", "delwarp")) bind(name, "warps", warpCommands);
        for (String name : List.of("spawn", "setspawn")) bind(name, "spawn", warpCommands);

        // Teleport requests, /back, /rtp
        TeleportCommands teleportCommands = new TeleportCommands(config, teleports, tpa, rtp);
        for (String name : List.of("tpa", "tpahere", "tpaccept", "tpdeny", "tpcancel")) bind(name, "tpa", teleportCommands);
        bind("back", null, teleportCommands); // /back is part of the always-on teleport core
        bind("rtp", "rtp", teleportCommands);

        // Trading
        trades = new TradeManager(plugin, db, config, economy);
        modules.bind("trade", listenerModule("trade", trades, () -> { }, () -> trades.shutdown("trading was turned off.")));
        bind("trade", "trade", new TradeCommand(config, trades));

        // Kits
        kits = new KitManager(plugin, ranks); // ranks are already loaded above: a kit's rank: is checked against them
        kits.reload();
        KitService kitService = new KitService(plugin, db, config, kits, new KitStore(db), economy, ranks);
        modules.bind("kits", listenerModule("kits", kitService, () -> { }, () -> { }));
        KitCommands kitCommands = new KitCommands(config, kitService, audit);
        bind("kit", "kits", kitCommands);
        bind("kits", "kits", kitCommands);
        bind("kitreset", "kits", new KitResetCommand(plugin, db, config, kitService, directory));

        // Statistics and profiles
        StatsStore statsStore = new StatsStore(db);
        tracker = new StatsTracker(plugin, db, statsStore);
        modules.bind("stats", listenerModule("stats", tracker, tracker::start, tracker::shutdown));
        StatsCommands statsCommands = new StatsCommands(plugin, db, config, statsStore, tracker, directory, economyStore, homes);
        for (String name : List.of("profile", "stats", "playtime", "seen")) bind(name, "stats", statsCommands);

        // Moderation: mutes, warnings and freezes. The listener is the whole module: switching
        // it off unregisters it, so nobody is muted or frozen, and the stored mutes stay for when it is switched on.
        ModStore modStore = new ModStore(db);
        ModService modService = new ModService(modStore);
        ModListener modListener = new ModListener(plugin, modService, config::mutedBlockedCommands, config::frozenAllowedCommands);
        ModCommands modCommands = new ModCommands(plugin, db, config, modService, directory);
        SanctionStore sanctionStore = new SanctionStore(db);
        SanctionCommands sanctionCommands = new SanctionCommands(plugin, db, sanctionStore, modService, directory, audit);
        // Bans are enforced by SanctionCommands as a login listener, registered and removed together with the mute listener.
        modules.bind("moderation", listenerModule("moderation", List.of(modListener, sanctionCommands),
                () -> modListener.loadOnline(Bukkit.getOnlinePlayers()), modService::shutdown));
        for (String name : List.of("mute", "unmute", "warn", "punishments", "freeze", "unfreeze")) bind(name, "moderation", modCommands);
        for (String name : List.of("kick", "ban", "tempban", "unban", "modhistory")) bind(name, "moderation", sanctionCommands);

        // Activity log: join, quit, death and (only when an admin lists them) commands. Like moderation, the listener
        // is the module: switching it off unregisters it and stops the prune timer, and the stored rows stay.
        LogService logService = new LogService(new LogStore(db));
        activityRuntime = new LogRuntime(plugin, db::async, config, logService);
        modules.bind("activity", listenerModule("activity", new LogListener(plugin, db::async, logService), activityRuntime::start, activityRuntime::stop));
        bind("activity", "activity", new ActivityCommand(plugin, db, config, logService, directory));

        // Announcements: a rotating chat message on a main-thread timer. The timer is the module: switching it off
        // cancels it. Nothing is stored in the database.
        AnnounceService announceService = new AnnounceService();
        announceRuntime = new AnnounceRuntime(plugin, config, announceService);
        modules.bind("announcements", lifecycle(announceRuntime::start, announceRuntime::stop));
        bind("announcements", "announcements", new AnnounceCommand(config, announceService, announceRuntime));

        // Spawn protection: one listener that refuses break, place and interact near a world spawn. The listener is the
        // module: switching it off unregisters it. Nothing is stored in the database.
        ProtectService protectService = new ProtectService();
        ProtectListener protectListener = new ProtectListener(protectService);
        protectRuntime = new ProtectRuntime(plugin, config, protectService);
        modules.bind("protection", listenerModule("protection", protectListener, protectRuntime::start, protectRuntime::stop));
        bind("protection", "protection", new ProtectCommand(config, protectService));

        // ---- BETA-02 -----------------------------------------------------------------------------------------
        AdminUtilCommands adminUtils = new AdminUtilCommands(settings);
        modules.bind("adminutils", listenerModule("adminutils", adminUtils, adminUtils::start, adminUtils::shutdown));
        for (String name : com.mcserver.discordbot.game.admin.AdminRules.COMMANDS) {
            if (!SHARED.contains(name)) bind(name, "adminutils", adminUtils); // the others are shared, see below
        }

        SocialModule social = new SocialModule(plugin, db, settings, new SocialStore(db), directory);
        modules.bind("social", listenerModule("social", social, social::start, social::stop));
        for (String name : List.of("msg", "reply", "ignore", "nick", "socialspy", "msgtoggle")) bind(name, "social", social);

        MailCommand mail = new MailCommand(plugin, db, settings, new MailStore(db), directory);
        modules.bind("mail", listenerModule("mail", mail, mail::start, () -> { }));
        bind("mail", "mail", mail);

        ChatModule chat = new ChatModule(settings, ranks, outside::fill);
        modules.bind("chat", listenerModule("chat", chat, () -> { }, chat::clear));
        bind("channel", "chat", chat);

        ChatFilterListener chatFilter = new ChatFilterListener(settings, config);
        modules.bind("chatfilter", listenerModule("chatfilter", chatFilter, () -> { }, chatFilter::clear));

        VisualsListener visuals = new VisualsListener(plugin, settings, outside::fill);
        modules.bind("visuals", listenerModule("visuals", visuals, visuals::start, visuals::stop));

        // ---- BETA-03 -----------------------------------------------------------------------------------------
        WhitelistStore whitelistStore = new WhitelistStore(db);
        StaffModule staff = new StaffModule(plugin, db, settings, whitelistStore, audit);
        modules.bind("staff", listenerModule("staff", staff, () -> { }, staff::stop));
        for (String name : List.of("vanish", "staffchat", "maintenance", "restartwarn", "wlrequests")) bind(name, "staff", staff);

        ReportCommands reports = new ReportCommands(plugin, db, settings, new ReportStore(db), directory, audit);
        modules.bind("reports", lifecycle(() -> { }, reports::clear));
        bind("report", "reports", reports);
        bind("reports", "reports", reports);

        com.mcserver.discordbot.game.mod.AppealDesk appealDesk =
                new com.mcserver.discordbot.game.mod.AppealDesk(new AppealStore(db), modService, sanctionStore);
        AppealCommands appeals = new AppealCommands(plugin, db, appealDesk, audit);
        modules.bind("appeals", lifecycle(() -> { }, () -> { }));
        bind("appeal", "appeals", appeals);
        bind("appeals", "appeals", appeals);

        ClaimModule claims = new ClaimModule(plugin, db, settings, new ClaimStore(db), directory, audit, outside);
        modules.bind("claims", listenerModule("claims", claims, claims::start, claims::stop));
        for (String name : List.of("claim", "unclaim", "trust", "untrust", "claims", "claimflag")) bind(name, "claims", claims);

        BlockLogModule blockLog = new BlockLogModule(plugin, db, settings, new BlockLogStore(db), directory, audit);
        modules.bind("blocklog", listenerModule("blocklog", blockLog, blockLog::start, blockLog::stop));
        bind("blocklog", "blocklog", blockLog);

        bind("audit", null, new AuditCommand(plugin, db, audit));

        // ---- economy and progression. Each needs the economy module (declared in ModuleCatalog). ------
        // Shared: the delivery box (/collect, always available) and the progression hub (counters, achievements, seasons).
        com.mcserver.discordbot.game.progress.DeliveryStore deliveryStore = new com.mcserver.discordbot.game.progress.DeliveryStore(db);
        com.mcserver.discordbot.game.progress.Deliveries deliveries = new com.mcserver.discordbot.game.progress.Deliveries(plugin, db, deliveryStore);
        plugin.getServer().getPluginManager().registerEvents(deliveries, plugin);
        bind("collect", null, deliveries);
        com.mcserver.discordbot.game.progress.Progression progression = new com.mcserver.discordbot.game.progress.Progression(
                plugin, db, settings, economyStore, deliveryStore, config::currencySymbol);

        com.mcserver.discordbot.game.rewards.DailyCommand daily = new com.mcserver.discordbot.game.rewards.DailyCommand(
                plugin, db, config, settings, new com.mcserver.discordbot.game.rewards.DailyStore(db, economyStore), progression);
        modules.bind("rewards", listenerModule("rewards", daily, () -> { }, daily::clear));
        bind("daily", "rewards", daily);

        com.mcserver.discordbot.game.banknote.BanknoteModule banknotes = new com.mcserver.discordbot.game.banknote.BanknoteModule(
                plugin, db, config, settings, new com.mcserver.discordbot.game.banknote.BanknoteStore(db, economyStore));
        modules.bind("banknotes", listenerModule("banknotes", banknotes, () -> { }, banknotes::clear));
        bind("withdraw", "banknotes", banknotes);

        com.mcserver.discordbot.game.shop.ShopModule shop = new com.mcserver.discordbot.game.shop.ShopModule(plugin, config, settings, economy);
        modules.bind("shop", lifecycle(shop::start, shop::clear));
        bind("shop", "shop", shop);
        bind("sell", "shop", shop);

        com.mcserver.discordbot.game.bounty.BountyModule bounties = new com.mcserver.discordbot.game.bounty.BountyModule(
                plugin, db, config, settings, new com.mcserver.discordbot.game.bounty.BountyStore(db, economyStore), directory, progression);
        modules.bind("bounties", listenerModule("bounties", bounties, () -> { }, () -> { }));
        bind("bounty", "bounties", bounties);

        bind("bank", "bank", new com.mcserver.discordbot.game.bank.BankCommand(plugin, db, config, settings,
                new com.mcserver.discordbot.game.bank.BankStore(db, economyStore)));
        modules.bind("bank", lifecycle(() -> { }, () -> { }));

        com.mcserver.discordbot.game.auction.AuctionModule auction = new com.mcserver.discordbot.game.auction.AuctionModule(plugin, db, config, settings,
                new com.mcserver.discordbot.game.auction.AuctionStore(db, economyStore, deliveryStore), deliveries, progression);
        modules.bind("auction", lifecycle(auction::start, auction::stop));
        bind("ah", "auction", auction);

        jobs = new com.mcserver.discordbot.game.jobs.JobsModule(plugin, db, config, settings,
                new com.mcserver.discordbot.game.jobs.JobStore(db), economyStore, progression);
        modules.bind("jobs", listenerModule("jobs", jobs, jobs::start, jobs::stop));
        bind("jobs", "jobs", jobs);

        quests = new com.mcserver.discordbot.game.quests.QuestsModule(plugin, db, config, settings,
                new com.mcserver.discordbot.game.quests.QuestStore(db, economyStore), progression);
        modules.bind("quests", listenerModule("quests", quests, quests::start, quests::stop));
        bind("quests", "quests", quests);

        com.mcserver.discordbot.game.progress.ProgressCommands progressCommands =
                new com.mcserver.discordbot.game.progress.ProgressCommands(plugin, db, config, settings, progression);
        modules.bind("achievements", lifecycle(() -> { }, () -> { }));
        bind("achievements", "achievements", progressCommands);
        modules.bind("seasons", lifecycle(() -> { }, () -> { }));
        bind("season", "seasons", progressCommands);

        com.mcserver.discordbot.game.crates.CratesModule crates = new com.mcserver.discordbot.game.crates.CratesModule(
                plugin, db, config, progression, deliveries, directory, audit);
        modules.bind("crates", lifecycle(crates::start, () -> { }));
        bind("crate", "crates", crates);

        com.mcserver.discordbot.game.backpack.BackpackModule backpacks = new com.mcserver.discordbot.game.backpack.BackpackModule(
                plugin, db, new com.mcserver.discordbot.game.backpack.BackpackStore(db), settings);
        modules.bind("backpacks", listenerModule("backpacks", backpacks, () -> { }, backpacks::stop));
        // /enderchest <player> stays the operators' look into somebody's ender chest.
        share("enderchest", "backpacks", "cubora.backpack", backpacks, adminUtils, args -> args.length > 0 && !args[0].equals("2"));

        com.mcserver.discordbot.game.workstation.WorkstationsModule workstations = new com.mcserver.discordbot.game.workstation.WorkstationsModule();
        modules.bind("workstations", lifecycle(() -> { }, () -> { }));
        for (String name : com.mcserver.discordbot.game.workstation.WorkstationsModule.COMMANDS) {
            if (!SHARED.contains(name)) bind(name, "workstations", workstations);
            else share(name, "workstations", "cubora.workstations", workstations, adminUtils, args -> false);
        }

        com.mcserver.discordbot.game.combat.CombatLogModule combatlog = new com.mcserver.discordbot.game.combat.CombatLogModule(settings);
        modules.bind("combatlog", listenerModule("combatlog", combatlog, () -> { }, combatlog::stop));

        // ---- server modes. All ship switched off; /profiles or /settings turns them on. --------------
        WorldRulesModule worldRules = new WorldRulesModule(settings);
        modules.bind("worldrules", listenerModule("worldrules", worldRules, () -> { }, () -> { }));
        bind("worldrules", "worldrules", worldRules);
        java.util.function.BiPredicate<String, String> moneyOff = (world, moduleId) -> running("worldrules") && worldRules.moneyOff(world, moduleId);
        commandGate.worldRules((world, moduleId) -> config.moduleOffInWorld(world, moduleId) || moneyOff.test(world, moduleId) || !moduleId.equals("twists") && worlds.off(world, moduleId)); // /twist says itself which worlds have one
        jobs.unpaidWorlds(world -> moneyOff.test(world, "jobs"));

        // Always on, so nobody stays a spectator, or in creative with items kept aside, when a module is switched off.
        LifeStore lifeStore = new LifeStore(db);
        EliminationGuard elimination = new EliminationGuard(plugin, this::running);
        plugin.getServer().getPluginManager().registerEvents(elimination, plugin);
        HeartsModule hearts = new HeartsModule(plugin, db, settings, lifeStore, elimination, directory, audit);
        modules.bind("hearts", listenerModule("hearts", hearts, hearts::start, hearts::stop));
        bind("hearts", "hearts", hearts);
        HardcoreModule hardcore = new HardcoreModule(plugin, db, settings, lifeStore, elimination, directory, audit);
        modules.bind("hardcore", listenerModule("hardcore", hardcore, hardcore::start, hardcore::stop));
        bind("lives", "hardcore", hardcore);

        ModeWorlds modeWorlds = new ModeWorlds(plugin, db);
        PlotsModule plots = new PlotsModule(plugin, db, settings, new PlotStore(db), modeWorlds, teleports, directory, audit);
        CreativeKeeper keeper = new CreativeKeeper(plugin, db, w -> plots.creativeIn(w) && !worlds.keepsItems(w));
        plots.keeper(keeper);
        plugin.getServer().getPluginManager().registerEvents(keeper, plugin);
        // The arena keeper is always on too: whoever left the server mid-match gets their things back on joining.
        com.mcserver.discordbot.game.arena.PlayerKeeper matchKeeper = new com.mcserver.discordbot.game.arena.PlayerKeeper(plugin, db);
        plugin.getServer().getPluginManager().registerEvents(matchKeeper, plugin);
        // Always on: what a prank took out of sight is given back, also after a crash with the module off by now.
        plugin.getServer().getPluginManager().registerEvents(new com.mcserver.discordbot.game.troll.HiddenItems(), plugin);
        commandGate.playerRule((player, command, moduleId) -> com.mcserver.discordbot.game.login.LoginModule.waiting(player) ? "Log in first." : matchKeeper.busy(player) && !"arenas".equals(moduleId) && CreativeKeeper.handsOut(command, moduleId)
                ? "That is closed during a match. /arena leave ends it for you."
                : keeper.busy(player) ? keeper.refusal(player, command, moduleId) : worlds.refusal(player, command, moduleId));
        modules.bind("plots", listenerModule("plots", List.of(plots, new BlastGuard(w -> plots.creativeIn(w) && !settings.getBoolean("plots.explosions") && !worlds.keepsItems(w))), plots::start, plots::stop));
        bind("plot", "plots", plots);

        islands = new IslandsModule(plugin, db, config, settings, new IslandStore(db, economyStore), modeWorlds, teleports, progression, deliveries, directory, audit);
        modules.bind("islands", listenerModule("islands", islands, islands::start, islands::stop));
        bind("island", "islands", islands);
        bind("skillissue", "islands", islands);

        // The keeper is always on, like the two above: items of another world must find their way back.
        WorldStore worldStore = new WorldStore(db);
        WorldKeeper worldKeeper = new WorldKeeper(plugin, db, worldStore);
        plugin.getServer().getPluginManager().registerEvents(worldKeeper, plugin);
        worlds = new WorldsModule(plugin, db, settings, modules, worldStore, worldKeeper, plots, islands, teleports, audit);
        modules.bind("worlds", listenerModule("worlds", List.of(worlds, new BlastGuard(worlds::quiet)), worlds::start, worlds::stop));
        bind("worlds", "worlds", worlds);
        hearts.worlds(w -> worlds.off(w, "hearts"), worlds::several);
        hardcore.worlds(w -> worlds.off(w, "hardcore"), worlds::several);
        worlds.onChange(p -> {
            hearts.changedWorld(p);
            hardcore.changedWorld(p);
        });
        worldKeeper.others(p -> keeper.busy(p) || matchKeeper.busy(p), p -> {
            keeper.check(p);
            hearts.changedWorld(p);
            hardcore.changedWorld(p);
            if (running("kits")) kitService.arrived(p);
        });
        elimination.worldSpawn(worlds::spawnFor);
        protectListener.radius(worlds::protectedBlocks);
        worlds.usualProtection(() -> protectService.settings().radius());
        // Gifts wait until someone is in a world where they belong, and never land in the lobby.
        java.util.function.BiPredicate<Player, String> worksHere = (p, module) -> {
            String world = p.getWorld().getName();
            return running(module) && !world.equals(ModeWorlds.hub()) && !worlds.off(world, module) && !config.moduleOffInWorld(world, module) && !moneyOff.test(world, module);
        };
        kitService.places(p -> worksHere.test(p, "kits") && worlds.itemsReady(p), worlds::inMain);
        daily.places(p -> worksHere.test(p, "rewards"));
        worldKeeper.onFirst((p, world) -> {
            if (running("kits")) kitService.begins(p, world);
        });
        islands.moneyOff(p -> worlds.off(p.getWorld().getName(), "economy"));
        trades.apart(worlds::apart);
        warpCommands.worldSpawns(worlds::spawnFor, worlds::setSpawn);

        com.mcserver.discordbot.game.twist.TwistsModule twists = new com.mcserver.discordbot.game.twist.TwistsModule(plugin, settings, worlds,
                (listener, deaf) -> WorldGate.register(plugin, listener, "twists", (world, module) -> deaf.test(world)));
        // Its own listener looks after everyone, wherever they go; only the twists themselves are kept to their world.
        modules.bind("twists", new ModuleLifecycle() {
            @Override public void enable() {
                plugin.getServer().getPluginManager().registerEvents(twists, plugin);
                twists.start();
            }

            @Override public void disable() {
                HandlerList.unregisterAll(twists);
                twists.stop();
            }
        });
        bind("twist", "twists", twists);

        plots.daylight(worlds::keepsItems);
        com.mcserver.discordbot.game.combat.OldCombatModule oldCombat = new com.mcserver.discordbot.game.combat.OldCombatModule(plugin, settings,
                world -> worlds.off(world, "oldcombat") || config.moduleOffInWorld(world, "oldcombat"));
        modules.bind("oldcombat", listenerModule("oldcombat", oldCombat, oldCombat::start, oldCombat::stop));
        java.util.function.Function<Player, org.bukkit.Location> worldExit = p -> {
            org.bukkit.Location own = worlds.spawnFor(p);
            if (own != null) return own;
            org.bukkit.Location first = plugin.getServer().getWorlds().get(0).getSpawnLocation().add(0.5, 0, 0.5);
            org.bukkit.Location safe = com.mcserver.discordbot.game.teleport.SafeLocation.adjust(first);
            return safe != null ? safe : first.getWorld().getHighestBlockAt(first).getLocation().add(0.5, 1, 0.5);
        };
        com.mcserver.discordbot.game.mainrules.MainRulesModule mainRules = new com.mcserver.discordbot.game.mainrules.MainRulesModule(plugin, settings, modules, worlds, audit,
                matchKeeper::busy, worldExit);
        modules.bind("mainrules", listenerModule("mainrules", mainRules.listeners(), mainRules::start, mainRules::stop));
        for (String name : List.of("keepinventory", "nether", "end")) bind(name, "mainrules", mainRules);
        com.mcserver.discordbot.game.unlock.UnlocksModule unlocks = new com.mcserver.discordbot.game.unlock.UnlocksModule(plugin, settings, audit,
                world -> worlds.off(world, "unlocks") || config.moduleOffInWorld(world, "unlocks"), matchKeeper::busy, worldExit);
        modules.bind("unlocks", listenerModule("unlocks", unlocks.listeners(), unlocks::start, unlocks::stop));
        bind("unlocks", "unlocks", unlocks);

        com.mcserver.discordbot.game.skin.SkinsModule skins = new com.mcserver.discordbot.game.skin.SkinsModule(plugin);
        modules.bind("skins", listenerModule("skins", skins, skins::start, skins::stop));

        com.mcserver.discordbot.game.oneblock.OneBlockModule oneBlock = new com.mcserver.discordbot.game.oneblock.OneBlockModule(plugin, settings, worlds);
        worlds.oneBlockSpawn(oneBlock::spawn);
        modules.bind("oneblock", listenerModule("oneblock", oneBlock, oneBlock::start, oneBlock::stop));

        mines = new MinesModule(plugin, db, config, settings, new MineStore(db, economyStore), teleports, directory, audit, outside);
        modules.bind("mines", listenerModule("mines", mines, mines::start, mines::stop));
        for (String name : List.of("mine", "rankup", "prestige")) bind(name, "mines", mines);

        FactionsModule factions = new FactionsModule(plugin, db, config, settings, new FactionStore(db, economyStore), teleports, modService, directory, audit, outside);
        modules.bind("factions", listenerModule("factions", factions, factions::start, factions::stop));
        bind("faction", "factions", factions);

        RoleplayModule roleplay = new RoleplayModule(plugin, db, settings, new RoleplayStore(db), directory, audit);
        modules.bind("roleplay", listenerModule("roleplay", roleplay, roleplay::start, roleplay::stop));
        for (String name : List.of("character", "ooc", "emote", "roll")) bind(name, "roleplay", roleplay);

        // ---- Permission groups and chest shops. Both ship switched off. -------------------------------------------
        com.mcserver.discordbot.game.perm.GroupsModule groups = new com.mcserver.discordbot.game.perm.GroupsModule(plugin, db, settings,
                new com.mcserver.discordbot.game.perm.GroupStore(db), directory, audit, outside, name -> ranks.all().find(name).isPresent());
        modules.bind("groups", listenerModule("groups", groups, groups::start, groups::stop));
        bind("group", "groups", groups);
        com.mcserver.discordbot.game.chestshop.ShopStore shopStore = new com.mcserver.discordbot.game.chestshop.ShopStore(db, economyStore, deliveries.store());
        // Also with the module off: items of a trade that a stopped server left half done belong to someone.
        int halfDone = shopStore.recover(java.time.Instant.now().getEpochSecond());
        if (halfDone > 0) plugin.getLogger().info("Items of " + halfDone + " unfinished chest shop trade(s) wait in /collect.");
        com.mcserver.discordbot.game.chestshop.ChestShopsModule chestShops = new com.mcserver.discordbot.game.chestshop.ChestShopsModule(plugin, db, config, settings,
                economy, shopStore, audit, p -> {
            if (worlds.off(p.getWorld().getName(), "chestshops") || config.moduleOffInWorld(p.getWorld().getName(), "chestshops") || moneyOff.test(p.getWorld().getName(), "chestshops")) return "Chest shops are closed in this world.";
            if (keeper.busy(p) || matchKeeper.busy(p) || worldKeeper.pending(p)) return "Not with the items you have right now.";
            if (running("moderation") && modService.isFrozen(p.getUniqueId())) return "You are frozen by staff.";
            if (running("trade") && trades.isTrading(p.getUniqueId())) return "Finish your trade first.";
            return null;
        });
        modules.bind("chestshops", listenerModule("chestshops", chestShops.listener(), chestShops::start, chestShops::stop));
        bind("chestshop", "chestshops", chestShops);

        // ---- friends, parties and clans. Each works without the others and ships switched off. ----------
        com.mcserver.discordbot.game.group.Privacy privacy = new com.mcserver.discordbot.game.group.Privacy(db);
        com.mcserver.discordbot.game.group.GroupChat.Focus focus = new com.mcserver.discordbot.game.group.GroupChat.Focus();
        com.mcserver.discordbot.game.friend.FriendsModule friends = new com.mcserver.discordbot.game.friend.FriendsModule(plugin, db, settings,
                new com.mcserver.discordbot.game.friend.FriendStore(db), directory, privacy, social, teleports, tpa, () -> running("tpa"));
        privacy.friends(friends::areFriends);
        modules.bind("friends", listenerModule("friends", friends, friends::start, friends::stop));
        bind("friend", "friends", friends);

        com.mcserver.discordbot.game.party.PartiesModule parties = new com.mcserver.discordbot.game.party.PartiesModule(plugin, settings, privacy,
                social, teleports, focus, roleplay::speaking);
        modules.bind("parties", listenerModule("parties", parties.listeners(), parties::start, parties::stop));
        bind("party", "parties", parties);

        ClansModule clans = new ClansModule(plugin, db, config, settings, new ClanStore(db, economyStore), privacy, social, teleports, audit, focus, roleplay::speaking);
        modules.bind("clans", listenerModule("clans", clans.listeners(), clans::start, clans::stop));
        bind("team", "clans", clans);
        chat.clanTag(clans::chatTag);

        // ---- arenas, minigames and server events. Both work alone and ship switched off. ---------------
        com.mcserver.discordbot.game.arena.PlayRewards playRewards = new com.mcserver.discordbot.game.arena.PlayRewards(
                db, progression, config::currencySymbol, () -> running("economy"));
        com.mcserver.discordbot.game.arena.ArenasModule arenas = new com.mcserver.discordbot.game.arena.ArenasModule(plugin, db, config, settings,
                new com.mcserver.discordbot.game.arena.ArenaStore(db), matchKeeper, playRewards, progression, audit, p -> {
            if (keeper.busy(p)) return "Leave the creative world first.";
            if (worldKeeper.pending(p)) return "Your items are on their way. Try again in a moment.";
            if (hunts.test(p)) return "Not during a Manhunt. /manhunt leave takes you out.";
            if (elimination.isOut(p)) return "You are out of the game at the moment.";
            if (running("hearts") && hearts.fighting(p) || running("combatlog") && combatlog.fighting(p)) return "Finish your fight first.";
            if (running("moderation") && modService.isFrozen(p.getUniqueId())) return "You are frozen by staff.";
            if (running("trade") && trades.isTrading(p.getUniqueId())) return "Finish your trade first.";
            if (running("staff") && staff.isVanished(p.getUniqueId())) return "You are vanished. Use /vanish first.";
            return null;
        }, outside);
        com.mcserver.discordbot.game.hunt.ManhuntModule manhunt = new com.mcserver.discordbot.game.hunt.ManhuntModule(plugin, settings, worlds, audit, p -> {
            if (keeper.busy(p)) return "Leave the creative world first.";
            if (matchKeeper.busy(p)) return "Not during a match. /arena leave takes you out.";
            if (worldKeeper.pending(p)) return "Your items are on their way. Try again in a moment.";
            if (running("hearts") && hearts.fighting(p) || running("combatlog") && combatlog.fighting(p)) return "Finish your fight first.";
            if (running("moderation") && modService.isFrozen(p.getUniqueId())) return "You are frozen by staff.";
            if (running("trade") && trades.isTrading(p.getUniqueId())) return "Finish your trade first.";
            return null;
        });
        modules.bind("manhunt", listenerModule("manhunt", manhunt, manhunt::start, manhunt::stop));
        bind("manhunt", "manhunt", manhunt);
        hunts = manhunt::hunting;
        twists.manhunt(manhunt::running);
        hearts.exempt(matchKeeper::busy);
        combatlog.exempt(matchKeeper::busy);
        arenas.parties(u -> running("parties") ? parties.of(u) : null);
        modules.bind("arenas", listenerModule("arenas", arenas.listeners(), arenas::start, arenas::stop));
        for (String name : List.of("arena", "duel")) bind(name, "arenas", arenas);
        java.util.function.Function<Player, String> stays = p -> {
            if (keeper.busy(p)) return "Leave the creative world first.";
            if (hunts.test(p)) return "Not during a Manhunt. /manhunt leave takes you out.";
            if (elimination.isOut(p) && !worlds.several()) return "You are out of the game at the moment.";
            if (running("hearts") && hearts.fighting(p) || running("combatlog") && combatlog.fighting(p)) return "Finish your fight first.";
            if (running("moderation") && modService.isFrozen(p.getUniqueId())) return "You are frozen by staff.";
            if (running("trade") && trades.isTrading(p.getUniqueId())) return "Finish your trade first.";
            return null;
        };
        com.mcserver.discordbot.game.hub.HubModule hub = new com.mcserver.discordbot.game.hub.HubModule(plugin, db, settings, new com.mcserver.discordbot.game.hub.HubStore(db),
                teleports, arenas, audit, this::running, matchKeeper::busy, stays, warpCommands::spawnLocation);
        protectListener.leaveAlone(world -> running("hub") && hub.protects(world));
        hub.worlds(worlds);
        worlds.hub(hub);
        worlds.players(stays, matchKeeper::busy);
        // Always on: nobody comes in while the worlds or the lobby are being made.
        FrontDoor door = new FrontDoor(plugin, () -> worlds.making() || hub.building());
        plugin.getServer().getPluginManager().registerEvents(door, plugin);
        worlds.closing(door::busy);
        hub.closing(door::busy);
        door.start();
        modules.bind("hub", listenerModule("hub", hub.listeners(), hub::start, hub::stop));
        bind("hub", "hub", hub);
        com.mcserver.discordbot.game.sheep.SheepModule sheep = new com.mcserver.discordbot.game.sheep.SheepModule(plugin, settings, audit, p -> {
            if (matchKeeper.busy(p) || hunts.test(p)) return "Not during a match.";
            if (hub.onParkour(p.getUniqueId())) return "Not from the parkour.";
            if (running("hearts") && hearts.fighting(p) || running("combatlog") && combatlog.fighting(p)) return "Finish your fight first.";
            if (running("staff") && staff.isVanished(p.getUniqueId())) return "You are vanished. Use /vanish first.";
            return null;
        });
        modules.bind("sheep", listenerModule("sheep", sheep, sheep::start, sheep::stop));
        bind("sheep", "sheep", sheep);
        com.mcserver.discordbot.game.troll.TrollModule troll = new com.mcserver.discordbot.game.troll.TrollModule(plugin, settings, audit, p -> {
            if (matchKeeper.busy(p) || hunts.test(p) || sheep.playing(p)) return "In a match.";
            if (hub.onParkour(p.getUniqueId())) return "On the parkour.";
            if (running("hearts") && hearts.fighting(p) || running("combatlog") && combatlog.fighting(p)) return "In a fight.";
            if (running("staff") && staff.isVanished(p.getUniqueId())) return "Vanished.";
            return null;
        });
        modules.bind("troll", listenerModule("troll", troll, troll::start, troll::stop));
        bind("troll", "troll", troll);
        com.mcserver.discordbot.game.sound.SoundsModule sounds = new com.mcserver.discordbot.game.sound.SoundsModule(plugin, settings);
        sounds.only(() -> {
            java.util.Set<String> out = new java.util.HashSet<>();
            if (running("twists")) worlds.twisted().forEach((ground, choice) -> {
                if (com.mcserver.discordbot.game.twist.Twists.picked(choice).contains(com.mcserver.discordbot.game.twist.Twists.VOICES)) out.addAll(ground.worlds());
            });
            return out;
        });
        modules.bind("sounds", listenerModule("sounds", sounds, sounds::start, sounds::stop));
        bind("sounds", "sounds", sounds);
        com.mcserver.discordbot.game.login.LoginModule login = new com.mcserver.discordbot.game.login.LoginModule(plugin, db, settings, audit);
        modules.bind("login", listenerModule("login", login.listeners(), login::start, login::stop));
        bind("login", "login", login);
        bind("password", "login", login);
        com.mcserver.discordbot.game.gameevent.EventsModule gameEvents = new com.mcserver.discordbot.game.gameevent.EventsModule(plugin, db, config, settings,
                new com.mcserver.discordbot.game.gameevent.EventStore(db, com.mcserver.discordbot.game.gameevent.EventsModule::isItem), arenas, playRewards, progression, audit, this::running);
        modules.bind("gameevents", listenerModule("gameevents", gameEvents, gameEvents::start, gameEvents::stop));
        bind("gameevent", "gameevents", gameEvents);

        // ---- automations, custom commands, menus and reward bundles. Each works alone and ships switched off.
        custom = new com.mcserver.discordbot.game.custom.CustomWiring(plugin, db, config, settings, economy, ranks, playRewards, directory, audit, this::running, matchKeeper::busy);
        modules.bind("bundles", lifecycle(custom.bundles::start, () -> { }));
        bind("bundle", "bundles", custom.bundles);
        modules.bind("menus", lifecycle(custom.menus::start, custom.menus::stop));
        bind("menu", "menus", custom.menus);
        modules.bind("automation", listenerModule("automation", custom.automation, custom.automation::start, custom.automation::stop));
        bind("automation", "automation", custom.automationCommand);
        modules.bind("customcommands", lifecycle(custom.commands::start, custom.commands::stop));
        bind("customcommand", "customcommands", custom.commands);
        reports.onReport(custom.automation::reported);

        // ---- other plugins, the developer API, languages and moving data. ---------------------------------
        com.mcserver.discordbot.game.hook.PlayerFacts facts = new com.mcserver.discordbot.game.hook.PlayerFacts(db, config, economy, ranks, statsStore, clans::clanOf, outside, this::running);
        facts.groups(groups::shownGroup, groups::ends);
        com.mcserver.discordbot.game.hook.HooksWiring hooks = new com.mcserver.discordbot.game.hook.HooksWiring(plugin, settings, modules, config, economy, directory, outside, facts);
        bind("integrations", null, hooks);
        com.mcserver.discordbot.game.api.ApiModule api = new com.mcserver.discordbot.game.api.ApiModule(plugin, db, settings, modules, config, economy, ranks, clans::clanOf, claims::ownerAt, facts, outside);
        com.mcserver.discordbot.game.panel.PanelModule panel = new com.mcserver.discordbot.game.panel.PanelModule(plugin, settings, facts,
                worlds::placeName, (world, module) -> config.moduleOffInWorld(world, module) || worlds.off(world, module) || !running(module),
                p -> p.getWorld().getName().equals(ModeWorlds.hub()));
        com.mcserver.discordbot.game.panel.PanelQuestion panelQuestion = new com.mcserver.discordbot.game.panel.PanelQuestion(plugin, settings);
        if (panelQuestion.open()) plugin.getServer().getPluginManager().registerEvents(panelQuestion, plugin);
        modules.bind("panel", listenerModule("panel", panel, panel::start, panel::stop));
        bind("panel", "panel", panel);
        modules.bind("api", listenerModule("api", api, api::start, api::stop));
        claims.mayClaim(api::mayClaim);
        factions.mayClaim(api::mayClaim);
        sanctionStore.onAdd((target, name, by, kind, reason, expires) -> api.punished(target, name, kind, by, reason, expires));
        modStore.onAdd(p -> api.punished(p.target(), p.targetName(), p.kind().name(), p.actorName(), p.reason(), p.expiresAt()));
        language = new com.mcserver.discordbot.game.lang.LanguageModule(plugin, settings);
        modules.bind("language", lifecycle(language::start, language::stop));
        bind("messages", "language", language);
        com.mcserver.discordbot.game.move.DataMoveModule dataMove = new com.mcserver.discordbot.game.move.DataMoveModule(plugin, db, config, economy, homes, warps, audit, this::running);
        modules.bind("datamove", lifecycle(() -> { }, dataMove::stop));
        bind("datamove", "datamove", dataMove);

        progression.onUnlock((player, a) -> {
            custom.automation.achieved(player, a.id(), a.name());
            api.achieved(player, a.id(), a.name());
        });
        gameEvents.listen(e -> {
            custom.automation.eventStarted(e);
            api.gameEvent(e, true);
        }, e -> {
            custom.automation.eventEnded(e);
            api.gameEvent(e, false);
        });
        arenas.onResult(result -> {
            gameEvents.arenaResult(result);
            custom.automation.matchPlayed(result);
            api.matchPlayed(result);
        });

        // ---- health, backups, security review, join protection and personal data. Each works alone and ships switched off.
        ops = new com.mcserver.discordbot.game.ops.OpsWiring(plugin, db, config, settings, directory, audit);
        modules.bind("health", listenerModule("health", ops.health, ops.health::start, ops.health::stop));
        bind("health", "health", ops.health);
        modules.bind("backups", lifecycle(ops.backups::start, ops.backups::stop));
        bind("backup", "backups", ops.backups);
        modules.bind("security", listenerModule("security", ops.security, ops.security::start, ops.security::stop));
        bind("security", "security", ops.security);
        modules.bind("joinguard", listenerModule("joinguard", ops.joinGuard, ops.joinGuard::start, ops.joinGuard::stop));
        bind("joinguard", "joinguard", ops.joinGuard);
        modules.bind("privacy", lifecycle(ops.privacy::start, ops.privacy::stop));
        bind("mydata", "privacy", ops.privacy);
        bind("datarequests", "privacy", ops.privacy);

        bind("cubora", null, new AdminCommand());
        bind("help", null, new HelpMenuCommand(plugin, settings));
        SettingsAdmin settingsAdmin = new SettingsAdmin(settings, modules, msg -> plugin.getLogger().warning(msg));
        settingsAdmin.commandLookup(commandOwners::commandsOf);
        SettingsMenus.Background background = new SettingsMenus.Background() {
            @Override public <T> void run(java.util.function.Supplier<T> work, java.util.function.Consumer<T> then) {
                com.mcserver.discordbot.game.util.Tasks.db(plugin, db, work, then);
            }
        };
        bind("settings", null, new SettingsCommand(settingsAdmin, new SettingsMenus(settingsAdmin, worlds::views, worlds::change, () -> discordSettings, background), () -> discordSettings, background));
        MinecraftSetup minecraftSetup = new MinecraftSetup(settingsAdmin, new SetupStateStore(db), System::currentTimeMillis,
                msg -> plugin.getLogger().warning(msg));
        bind("setup", null, new SetupCommand(minecraftSetup, new SetupMenus(minecraftSetup, config::describe, panelQuestion), config::describe));
        doctor = new com.mcserver.discordbot.game.doctor.Doctor(plugin, db, settings, modules, hooks, ops, () -> minecraftSetup.status().completed());
        ProfileService profiles = new ProfileService(settingsAdmin, settings, new ProfileStore(db), () -> java.time.Instant.now().getEpochSecond());
        bind("profiles", null, new ProfileCommand(profiles, audit, plugin.getDataFolder(), plugin.getLogger()));
        services = new Services(config, settings, economy, ranks, modService, sanctionStore, appealDesk, audit,
                directory, statsStore, staff, whitelistStore, clans, gameEvents, custom, ops, api, doctor, settingsAdmin, worlds, mainRules);
        plugin.getLogger().info("Gameplay systems ready (" + settings.registry().modules().stream()
                .filter(m -> m.side() == com.mcserver.discordbot.settings.ModuleSide.MINECRAFT).count() + " Minecraft modules).");
    }

    private boolean running(String moduleId) {
        return modules.state(moduleId) == ModuleManager.State.RUNNING;
    }

    /** The shared gameplay services, or null when gameplay did not start. */
    public Services services() {
        return services;
    }

    /** Lets {@code /settings discord} reach the bot's settings. */
    public void discordSettings(com.mcserver.discordbot.cross.DiscordSettings now) {
        discordSettings = now;
    }

    /** Attaches a Minecraft command that belongs to a Discord-side module (it needs the bot, so it is bound later). */
    public void bindFromDiscordSide(String name, String moduleId, CommandExecutor executor) {
        bind(name, moduleId, executor);
    }

    /** Called from onDisable, before the database closes. */
    public void disable() {
        // Modules (economy, homes, trade, kits, stats ...) are stopped by ModuleManager.shutdown(), which the plugin
        // calls first. What is left here is the always-on teleport core.
        MenuManager.closeAll(); // players must not keep a menu whose handlers belong to a stopped module
        if (tpa != null) tpa.shutdown();
        if (rtp != null) rtp.shutdown();
        if (teleports != null) teleports.shutdown();
    }

    private static ModuleLifecycle lifecycle(ThrowingRunnable enable, ThrowingRunnable disable) {
        return new ModuleLifecycle() {
            @Override public void enable() throws Exception { enable.run(); }
            @Override public void disable() throws Exception { disable.run(); }
        };
    }

    private interface ThrowingRunnable { void run() throws Exception; }

    /**
     * A module whose behaviour is one listener: switching it on registers the listener and runs {@code onEnable};
     * switching it off unregisters it and runs {@code onDisable}. Stored data is never touched. A feature that can differ
     * per world does not hear what happens in worlds where it is off.
     */
    private ModuleLifecycle listenerModule(String id, Listener listener, Runnable onEnable, Runnable onDisable) {
        return listenerModule(id, List.of(listener), onEnable, onDisable);
    }

    private ModuleLifecycle listenerModule(String id, List<Listener> listeners, Runnable onEnable, Runnable onDisable) {
        return new ModuleLifecycle() {
            @Override public void enable() {
                for (Listener listener : listeners) {
                    if (WorldsModule.perWorld(id)) WorldGate.register(plugin, listener, id, (world, module) -> worlds.off(world, module));
                    else plugin.getServer().getPluginManager().registerEvents(listener, plugin);
                }
                try {
                    onEnable.run();
                } catch (RuntimeException e) {
                    for (Listener listener : listeners) HandlerList.unregisterAll(listener);
                    throw e;
                }
            }

            @Override public void disable() {
                for (Listener listener : listeners) HandlerList.unregisterAll(listener);
                onDisable.run();
            }
        };
    }

    /**
     * Attaches a command. {@code moduleId} is the module that owns it (null = always available): while that module is
     * not running the command is refused with one consistent message and hidden from players' command lists.
     */
    /** Commands of the operator tools that everyone gets too, with the module that gives them to everyone. */
    private static final java.util.Set<String> SHARED = java.util.Set.of("enderchest", "workbench", "anvil");

    private void share(String name, String moduleId, String permission, CommandExecutor executor, CommandExecutor operators,
                       java.util.function.Predicate<String[]> wantsOperators) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            plugin.getLogger().warning("Command /" + name + " is missing from plugin.yml");
            return;
        }
        commandGate.share(command, moduleId, permission, executor, "adminutils", "cubora.adminutils." + name, operators, wantsOperators);
    }

    private void bind(String name, String moduleId, CommandExecutor executor) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) {
            plugin.getLogger().warning("Command /" + name + " is missing from plugin.yml");
            return;
        }
        commandGate.attach(command, moduleId, executor);
    }

    /** Keeps the last-known-name table current when the Discord linking listener is not running. */
    private final class NameRecorder implements Listener {
        @EventHandler
        public void onJoin(PlayerJoinEvent event) {
            Player p = event.getPlayer();
            long now = java.time.Instant.now().getEpochSecond();
            db.async(() -> db.update("INSERT INTO players(uuid, name, updated_at) VALUES (?,?,?)"
                    + " ON CONFLICT(uuid) DO UPDATE SET name = excluded.name, updated_at = excluded.updated_at",
                    p.getUniqueId().toString(), p.getName(), now));
        }
    }

    private static final class HomeLifecycle implements Listener {
        private final HomeStore homes;

        HomeLifecycle(HomeStore homes) {
            this.homes = homes;
        }

        @EventHandler
        public void onJoin(PlayerJoinEvent event) {
            homes.loadAsync(event.getPlayer().getUniqueId());
        }

        @EventHandler
        public void onQuit(PlayerQuitEvent event) {
            homes.unload(event.getPlayer().getUniqueId());
        }
    }

    /** /cubora reload re-reads the files, check looks for things to fix and report writes a file for support. */
    private final class AdminCommand implements CommandExecutor, TabCompleter {
        @Override
        public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
            // For everyone: the licence asks that players can find the credit and the source code. See NOTICE.md.
            if (args.length == 1 && args[0].equalsIgnoreCase("about")) {
                Msg.info(sender, "Cubora by botikaolife and contributors, https://github.com/botikaolife/cubora");
                Msg.info(sender, "Free software under the AGPL, version 3 or later, without any warranty. The source code is at that address.");
                return true;
            }
            if (!sender.hasPermission("cubora.admin")) {
                Msg.err(sender, "You don't have permission.");
                return true;
            }
            if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
                plugin.reloadConfig();
                // Ranks first: a kit's rank: is checked against the ranks just loaded.
                boolean ranksRead = ranks.reload();
                boolean kitsRead = kits.reload();
                modules.reconcile();
                activityRuntime.reload(); // applies the activity settings; after reconcile, so a module just switched on is not read twice
                announceRuntime.reload(); // same for the announcements: re-reads the list and restarts the timer if the interval changed
                protectRuntime.reload(); // and spawn protection: re-reads radius, worlds and actions
                if (running("jobs")) jobs.reload();
                if (running("quests")) quests.reload();
                if (running("islands")) islands.reload();
                if (running("mines")) mines.reload();
                custom.reload();
                if (running("language")) language.reload();
                if (kitsRead && ranksRead) {
                    Msg.ok(sender, "Reloaded config.yml, kits.yml and ranks.yml. Limits, cooldowns, messages, kits, ranks and feature switches apply now.");
                } else {
                    Msg.err(sender, "Reloaded config.yml, but "
                            + (!kitsRead && !ranksRead ? "kits.yml and ranks.yml" : !kitsRead ? "kits.yml" : "ranks.yml")
                            + " could not be read. What was loaded before stays in use; see the console.");
                }
            } else if (args.length == 1 && args[0].equalsIgnoreCase("check")) {
                doctor.show(sender);
            } else if (args.length == 1 && args[0].equalsIgnoreCase("report")) {
                doctor.report(sender);
            } else if (args.length == 1 && args[0].equalsIgnoreCase("load")) {
                LoadReport.send(sender, worlds::displayName);
            } else {
                Msg.info(sender, "Usage: /cubora <reload|check|report|load|about>");
            }
            return true;
        }

        @Override
        public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
            return args.length == 1 ? com.mcserver.discordbot.game.util.Lookup.matching(
                    sender.hasPermission("cubora.admin") ? List.of("reload", "check", "report", "load", "about") : List.of("about"), args) : List.of();
        }
    }
}
