package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.support.RulesService;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;

import java.awt.Color;
import java.util.List;
import java.util.Map;

/**
 * The first message in the channels {@code /setup} made, so a new server does not look empty. Only channels that did
 * not exist before get one, so running the setup again never posts twice.
 */
final class SetupContent {

    static final List<String> FIRST_RULES = List.of(
            "Be kind. No insults, hate or harassment.",
            "No cheats, hacked clients or exploits.",
            "Don't break or steal what others built.",
            "No spam and no advertising.",
            "Keep private things private, yours and everyone else's.",
            "Something wrong? Tell the staff instead of fighting.");

    private final RulesService rules;

    SetupContent(RulesService rules) {
        this.rules = rules;
    }

    /** @param color the theme's colour, or null for the usual one */
    void post(Guild guild, ServerBuilder.Result built, Integer color) {
        Map<String, String> ids = built.ids();
        for (String key : built.fresh()) {
            // A role key is no channel, so it is skipped here.
            TextChannel channel = guild.getTextChannelById(ids.get(key));
            if (channel == null || !channel.canTalk()) continue;
            EmbedBuilder embed = switch (key) {
                case "welcome" -> embed("Welcome to " + guild.getName(), welcome(ids));
                case "rules" -> embed("Rules", rulesText(guild.getId()));
                case "how-to-join" -> embed("How to join", howToJoin(ids));
                case "tickets" -> embed("Need help in private?", "Type `/ticket` and choose **open**. Only you and the staff will see it.");
                default -> null;
            };
            if (embed == null) continue;
            if (color != null) embed.setColor(new Color(color));
            channel.sendMessageEmbeds(embed.build()).queue(ok -> { }, err -> { });
        }
    }

    private static EmbedBuilder embed(String title, String text) {
        return EmbedUtil.base().setTimestamp(null).setTitle(title.length() > 200 ? title.substring(0, 200) : title).setDescription(text);
    }

    static String welcome(Map<String, String> ids) {
        StringBuilder out = new StringBuilder("Good to have you here! This is where everything is:\n");
        line(out, ids, "rules", "📜", "read this first");
        line(out, ids, "how-to-join", "🧭", "get into the Minecraft server");
        line(out, ids, Blueprint.CHAT, "💬", "come and say hi");
        line(out, ids, "help", "❓", "ask anything");
        line(out, ids, "suggestions", "💡", "tell us your ideas");
        return out.toString();
    }

    private static void line(StringBuilder out, Map<String, String> ids, String key, String emoji, String text) {
        if (ids.containsKey(key)) out.append('\n').append(emoji).append(" <#").append(ids.get(key)).append("> ").append(text);
    }

    static String howToJoin(Map<String, String> ids) {
        String ask = ids.containsKey(Blueprint.CHAT) ? " Ask for it in <#" + ids.get(Blueprint.CHAT) + ">." : "";
        return "**1.** Open Minecraft and choose **Multiplayer**, then **Add Server**.\n"
                + "**2.** Type in the server address." + ask + "\n"
                + "**3.** Join, then type `/link` here to connect your Minecraft and Discord accounts.";
    }

    private String rulesText(String guildId) {
        if (rules.rules(guildId).isEmpty()) rules.set(guildId, String.join(RulesService.SEPARATOR, FIRST_RULES));
        return rules.page(guildId, null).text();
    }
}
