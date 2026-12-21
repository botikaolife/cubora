package com.mcserver.discordbot.settings;

/** A settings request that was refused. The message is safe to show to the person who made it. */
public final class SettingException extends RuntimeException {
    public SettingException(String message) {
        super(message);
    }
}
