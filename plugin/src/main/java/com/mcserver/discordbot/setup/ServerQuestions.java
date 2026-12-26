package com.mcserver.discordbot.setup;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Answers when somebody in a chat asks for the server address or the Minecraft version. */
public final class ServerQuestions extends ListenerAdapter {

    private static final long PAUSE_MILLIS = 30_000;
    /** A longer message is only a question when it ends like one. */
    private static final int SHORT = 30;
    private static final Pattern ASKS = Pattern.compile(
            "(?<![\\p{L}\\p{N}])(ip|ip[- ]?c[ií]m(e|et)?|server address|szerverc[ií]m|version|verzi[oó](j[ua])?)(?![\\p{L}\\p{N}])");

    private final SetupService service;
    private final String version;
    private final Map<String, Long> answered = new ConcurrentHashMap<>();

    public ServerQuestions(SetupService service, String version) {
        this.service = service;
        this.version = version;
    }

    /** True for a short message, or a question, that names the address or the version. */
    static boolean asks(String text) {
        String clean = text.strip().toLowerCase(Locale.ROOT);
        if (clean.startsWith("/") || clean.startsWith("!") || clean.length() > 200) return false;
        return (clean.length() <= SHORT || clean.endsWith("?")) && ASKS.matcher(clean).find();
    }

    static String answer(String address, String version) {
        return answer(address, "", version);
    }

    static String answer(String address, String bedrock, String version) {
        String ip = address.isBlank() ? "📍 The server address is not set yet. Ask the owner of the server."
                : "📍 IP: `" + address.replace("`", "") + "`";
        if (!address.isBlank() && !bedrock.isBlank()) ip += "\n📱 Bedrock: " + ServerAddress.bedrockWords(bedrock);
        return version == null || version.isBlank() ? ip : ip + "\n🧩 Version: **" + version + "** (Java Edition)";
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (!event.isFromGuild() || event.getAuthor().isBot() || event.isWebhookMessage()) return;
        if (!asks(event.getMessage().getContentRaw()) || !event.getChannel().canTalk()) return;
        String guild = event.getGuild().getId();
        String address = service.address(guild);
        if (address.isBlank() && !service.isConfigured(guild) || !service.answersQuestions(guild)) return;
        long now = System.currentTimeMillis();
        String channel = event.getChannel().getId();
        if (now - answered.getOrDefault(channel, 0L) < PAUSE_MILLIS) return;
        answered.put(channel, now);
        event.getMessage().reply(answer(address, service.bedrock(guild), version)).mentionRepliedUser(false)
                .setAllowedMentions(EnumSet.noneOf(Message.MentionType.class)).queue(ok -> { }, err -> { });
    }
}
