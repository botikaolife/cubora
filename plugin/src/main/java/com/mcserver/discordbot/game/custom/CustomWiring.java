package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.arena.PlayRewards;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.rank.RankManager;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.List;
import java.util.function.Predicate;

/** Builds the automation and menu modules with the parts they share, and puts their example files in {@code custom/}. */
public final class CustomWiring {

    static final List<String> FILES = List.of("automations.yml", "commands.yml", "menus.yml", "bundles.yml", "templates.yml");

    public final ScriptRunner runner;
    public final AutomationModule automation;
    public final AutomationCommand automationCommand;
    public final CustomCommandsModule commands;
    public final MenusModule menus;
    public final BundlesCommand bundles;
    private final Templates templates;
    private final CustomFile<Bundle> bundleFile;

    public CustomWiring(Plugin plugin, Database db, GameConfig config, SettingsService settings, EconomyService economy, RankManager ranks, PlayRewards rewards,
                        PlayerDirectory directory, AuditLog audit, Predicate<String> running, Predicate<Player> busy) {
        File dir = new File(plugin.getDataFolder(), "custom");
        for (String name : FILES) if (!new File(dir, name).exists()) plugin.saveResource("custom/" + name, false);
        java.util.function.Consumer<String> warn = plugin.getLogger()::warning;
        AutoStore store = new AutoStore(db);
        templates = new Templates(new File(dir, "templates.yml"), warn);
        templates.reload();
        bundleFile = new CustomFile<>(new File(dir, "bundles.yml"), "bundles", (id, s) -> Bundle.parse(id, s, Editing::isItem), warn);
        runner = new ScriptRunner(plugin, db, config, settings, economy, ranks, rewards, running, bundleFile);
        automation = new AutomationModule(plugin, db, settings, store,
                new CustomFile<>(new File(dir, "automations.yml"), "rules", (id, s) -> Rule.parse(id, s, Editing::isItem), warn), runner, audit, busy);
        automationCommand = new AutomationCommand(plugin, db, automation, templates, directory, audit);
        commands = new CustomCommandsModule(plugin, db,
                new CustomFile<>(new File(dir, "commands.yml"), "commands", (id, s) -> CustomCommand.parse(id, s, Editing::isItem), warn), store, runner, templates, audit);
        menus = new MenusModule(plugin, db,
                new CustomFile<>(new File(dir, "menus.yml"), "menus", (id, s) -> MenuDef.parse(id, s, Editing::isItem), warn), store, runner, templates, audit);
        bundles = new BundlesCommand(plugin, db, bundleFile, runner, templates, directory, audit);
    }

    /** {@code /cubora reload}: reads the files of what is running. */
    public void reload() {
        templates.reload();
        if (runner.running("bundles")) bundleFile.reload();
        if (runner.running("automation")) automation.reload();
        if (runner.running("customcommands")) commands.reload();
        if (runner.running("menus")) menus.reload();
    }
}
