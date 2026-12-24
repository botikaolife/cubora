package com.mcserver.discordbot.game.protect;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The state of spawn protection while its module is on: the settings last read from config.yml, the problems found
 * while reading them, and when each player was last told about a refusal. No Bukkit types; the decisions are
 * {@link ProtectRules}. Nothing is stored in the database.
 */
public final class ProtectService {

    private volatile ProtectRules.Parsed current = new ProtectRules.Parsed(ProtectSettings.defaults(), List.of());
    private final Map<UUID, Long> lastNotice = new ConcurrentHashMap<>();

    /** Reads the three raw config values (null = key missing) and keeps the result; returns it so the caller can log the problems. */
    public ProtectRules.Parsed configure(Object radius, Object worlds, Object actions) {
        ProtectRules.Parsed parsed = ProtectRules.parse(radius, worlds, actions);
        current = parsed;
        return parsed;
    }

    public ProtectSettings settings() {
        return current.settings();
    }

    public List<String> problems() {
        return current.problems();
    }

    /** Whether the action must be refused; see {@link ProtectRules#blocks}. */
    public boolean refuses(ProtectAction action, String world, int spawnX, int spawnZ, int x, int z, boolean bypass) {
        return ProtectRules.blocks(current.settings(), action, world, spawnX, spawnZ, x, z, bypass);
    }

    /** The same, with another radius for this world. */
    public boolean refuses(int radius, ProtectAction action, String world, int spawnX, int spawnZ, int x, int z, boolean bypass) {
        ProtectSettings s = current.settings();
        return ProtectRules.blocks(new ProtectSettings(radius, s.worlds(), s.actions()), action, world, spawnX, spawnZ, x, z, bypass);
    }

    /** True when the player may be told about a refusal now; records the time when it is. */
    public boolean shouldNotify(UUID player, long nowMillis) {
        boolean[] yes = {false};
        lastNotice.compute(player, (id, last) -> {
            if (ProtectRules.mayNotify(last, nowMillis)) {
                yes[0] = true;
                return nowMillis;
            }
            return last;
        });
        return yes[0];
    }

    /** Forgets a player who left. */
    public void forget(UUID player) {
        lastNotice.remove(player);
    }

    /** Forgets everyone (module switched off). */
    public void clear() {
        lastNotice.clear();
    }
}
