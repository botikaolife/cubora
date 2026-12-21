package com.mcserver.discordbot.config;

import org.bukkit.configuration.Configuration;

import java.util.List;
import java.util.function.Supplier;

/** {@link ConfigSource} over a Bukkit {@code config.yml}. */
public final class BukkitConfigSource implements ConfigSource {

    private final Supplier<? extends Configuration> config;

    public BukkitConfigSource(Configuration config) {
        this.config = () -> config;
    }

    /** Reads through the supplier on every call, so a {@code reloadConfig()} that replaces the object is seen. */
    public BukkitConfigSource(Supplier<? extends Configuration> config) {
        this.config = config;
    }

    @Override
    public String getString(String path, String defaultValue) {
        return config.get().getString(path, defaultValue);
    }

    @Override
    public boolean getBoolean(String path, boolean defaultValue) {
        return config.get().getBoolean(path, defaultValue);
    }

    @Override
    public long getLong(String path, long defaultValue) {
        return config.get().getLong(path, defaultValue);
    }

    @Override
    public List<String> getStringList(String path) {
        return config.get().getStringList(path);
    }
}
