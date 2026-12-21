package com.mcserver.discordbot.config;

import java.util.List;

/**
 * The few reads {@link PluginConfig} needs, so the validation logic can be unit
 * tested with a plain map instead of a running server.
 */
public interface ConfigSource {
    String getString(String path, String defaultValue);

    boolean getBoolean(String path, boolean defaultValue);

    long getLong(String path, long defaultValue);

    List<String> getStringList(String path);
}
