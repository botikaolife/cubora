package com.mcserver.discordbot.game.ops;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.plugin.Plugin;

/** Builds the health, backup and security modules with the parts they share. */
public final class OpsWiring {

    public final OpsStore store;
    public final OpsAlerts alerts;
    public final HealthModule health;
    public final BackupsModule backups;
    public final SecurityModule security;
    public final JoinGuardModule joinGuard;
    public final PrivacyModule privacy;

    public OpsWiring(Plugin plugin, Database db, GameConfig config, SettingsService settings, PlayerDirectory directory, AuditLog audit) {
        store = new OpsStore(db);
        alerts = new OpsAlerts(plugin, db, store);
        health = new HealthModule(plugin, db, settings, store, alerts);
        backups = new BackupsModule(plugin, settings, config, db.schemaVersion(), audit, alerts);
        security = new SecurityModule(plugin, db, settings, store, alerts, audit);
        joinGuard = new JoinGuardModule(plugin, db, settings, alerts, audit);
        privacy = new PrivacyModule(plugin, db, settings, alerts, audit, directory);
    }
}
