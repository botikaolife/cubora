package com.mcserver.discordbot.game.protect;

import com.mcserver.discordbot.game.GameConfig;
import org.bukkit.plugin.Plugin;

/**
 * Gives {@link ProtectService} the config values when the module is switched on and on {@code /minecord reload},
 * and writes problems to the console. Main thread only. Switching the module off forgets the notice times only.
 */
public final class ProtectRuntime {

    private final Plugin plugin;
    private final GameConfig config;
    private final ProtectService service;
    private boolean running; // main thread only

    public ProtectRuntime(Plugin plugin, GameConfig config, ProtectService service) {
        this.plugin = plugin;
        this.config = config;
        this.service = service;
    }

    /** Module switched on: read the config. */
    public void start() {
        running = true;
        apply();
    }

    /** Module switched off. */
    public void stop() {
        running = false;
        service.clear();
    }

    /** {@code /minecord reload}: read the config again. */
    public void reload() {
        if (running) apply();
    }

    private void apply() {
        ProtectRules.Parsed read = service.configure(config.protectionRadius(), config.protectionWorlds(), config.protectionActions());
        for (String line : ProtectView.problemLines(read.problems(), 5)) plugin.getLogger().warning(line);
    }
}
