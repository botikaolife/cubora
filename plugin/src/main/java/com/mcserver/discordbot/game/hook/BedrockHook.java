package com.mcserver.discordbot.game.hook;

import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;

/** The {@code bedrock} module: asks Floodgate, or Geyser when it is alone, who plays on Bedrock Edition. */
final class BedrockHook extends Hook {

    private final Outside outside;
    private final java.util.function.BooleanSupplier typedAnswers;

    BedrockHook(Plugin plugin, Outside outside, java.util.function.BooleanSupplier typedAnswers) {
        super(plugin, "bedrock", "Geyser and Floodgate", "floodgate", "Geyser-Spigot");
        this.outside = outside;
        this.typedAnswers = typedAnswers;
    }

    @Override
    protected void attach(Plugin other) throws Exception {
        ClassLoader loader = other.getClass().getClassLoader();
        boolean floodgate = other.getName().equals("floodgate");
        Class<?> api = Reflect.type(loader, floodgate ? "org.geysermc.floodgate.api.FloodgateApi" : "org.geysermc.geyser.api.GeyserApi");
        Method get = Reflect.method(api, floodgate ? "getInstance" : "api");
        Method ask = Reflect.method(api, floodgate ? "isFloodgatePlayer" : "isBedrockPlayer", UUID.class);
        // Asked for each time: neither keeps the same object over a reload.
        outside.bedrock = player -> {
            Object now = Reflect.call(get, null);
            return now != null && Boolean.TRUE.equals(Reflect.call(ask, now, player));
        };
        outside.typedAnswers = typedAnswers;
    }

    @Override
    protected void detach() {
        outside.bedrock = player -> false;
        outside.typedAnswers = () -> false;
    }
}
