package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.guild.tickets.TicketDesk;
import com.mcserver.discordbot.support.RulesService;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageEditData;

import java.awt.Color;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The first message in the channels {@code /setup} made, so a new server does not look empty. Only channels that did
 * not exist before get one, so running the setup again never posts twice. The launcher can post one of them again.
 */
final class SetupContent {

    static final List<String> FIRST_RULES = List.of(
            "Be kind. No insults, hate or harassment.",
            "No cheats, hacked clients or exploits.",
            "Don't break or steal what others built.",
            "No spam and no advertising.",
            "Keep private things private, yours and everyone else's.",
            "Something wrong? Tell the staff instead of fighting.");

    /** The parts that have a message. */
    static final List<String> PARTS = List.of("welcome", "rules", "how-to-join", "tutorial", "tickets");

    /** Where the how-to-join message is, as {@code channel/message}: it changes with the server address. */
    private static final String JOIN_MESSAGE = "setup.join-message";

    /** @param version the Minecraft version people need. @param website where Cubora can be downloaded */
    record Facts(String version, String website) { }

    private final SettingsStore settings;
    private final RulesService rules;
    private final Predicate<String> ticketDesk;
    private final Facts facts;

    /** @param ticketDesk whether the ticket buttons work on this Discord server */
    SetupContent(SettingsStore settings, RulesService rules, Predicate<String> ticketDesk, Facts facts) {
        this.settings = settings;
        this.rules = rules;
        this.ticketDesk = ticketDesk;
        this.facts = facts;
    }

    /** @param color the theme's colour, or null for the usual one */
    void post(Guild guild, ServerBuilder.Result built, Integer color) {
        for (String key : PARTS) {
            if (!built.fresh().contains(key)) continue;
            TextChannel channel = guild.getTextChannelById(built.ids().get(key));
            if (channel != null && channel.canTalk()) send(guild, key, channel, built.ids(), color, error -> { });
        }
    }

    /** Posts one of the {@link #PARTS} into this channel. @param failed gets the reason */
    void send(Guild guild, String key, TextChannel channel, Map<String, String> ids, Integer color, Consumer<String> failed) {
        channel.sendMessage(message(guild, key, ids, color)).queue(sent -> {
            if (key.equals("how-to-join")) settings.set(guild.getId(), JOIN_MESSAGE, channel.getId() + "/" + sent.getId());
        }, error -> failed.accept(error.getMessage()));
    }

    /** Writes the present address into the how-to-join message, if the bot posted one and it is still there. */
    void refreshJoin(Guild guild, Map<String, String> ids, Integer color) {
        String[] place = settings.get(guild.getId(), JOIN_MESSAGE, "").split("/");
        TextChannel channel = place.length == 2 ? guild.getTextChannelById(place[0]) : null;
        if (channel == null || !channel.canTalk()) return;
        channel.editMessageById(place[1], MessageEditData.fromCreateData(message(guild, "how-to-join", ids, color))).queue(ok -> { }, err -> { });
    }

    private MessageCreateData message(Guild guild, String key, Map<String, String> known, Integer color) {
        Map<String, String> ids = new HashMap<>(known);
        ids.values().removeIf(id -> guild.getGuildChannelById(id) == null);
        MessageCreateBuilder out = new MessageCreateBuilder();
        EmbedBuilder embed = switch (key) {
            case "welcome" -> embed("Welcome to " + guild.getName(), welcome(ids));
            case "rules" -> embed("Rules", rulesText(guild.getId()));
            case "how-to-join" -> embed("How to join", howToJoin(ids, settings.get(guild.getId(), SetupService.ADDRESS_KEY, ""), facts.version()));
            case "tutorial" -> {
                if (facts.website() != null) out.setComponents(ActionRow.of(Button.link(facts.website(), "Get Cubora")));
                yield embed("How this place works", tutorial(ids, guild.getName()));
            }
            case "tickets" -> {
                if (!ticketDesk.test(guild.getId())) yield embed("Need help in private?", "Type `/ticket` and choose **open**. Only you and the staff will see it.");
                var row = TicketDesk.buttons(settings.get(guild.getId(), TicketDesk.TOPICS, ""));
                out.setComponents(row);
                yield embed("Need help?", "What is it about? Press a button, and a private chat opens that only you and the staff can see.");
            }
            default -> throw new IllegalArgumentException("There is no message called " + key + ".");
        };
        if (color != null) embed.setColor(new Color(color));
        return out.setEmbeds(embed.build()).build();
    }

    private static EmbedBuilder embed(String title, String text) {
        return EmbedUtil.base().setTimestamp(null).setTitle(title.length() > 200 ? title.substring(0, 200) : title).setDescription(text);
    }

    static String welcome(Map<String, String> ids) {
        StringBuilder out = new StringBuilder("Good to have you here! This is where everything is:\n");
        line(out, ids, "rules", "📜", "read this first");
        line(out, ids, "how-to-join", "🧭", "get into the Minecraft server");
        line(out, ids, "tutorial", "🎓", "how everything works");
        line(out, ids, Blueprint.CHAT, "💬", "come and say hi");
        line(out, ids, "help", "❓", "ask anything");
        line(out, ids, "tickets", "🎫", "talk to the staff in private");
        line(out, ids, "suggestions", "💡", "tell us your ideas");
        return out.toString();
    }

    private static void line(StringBuilder out, Map<String, String> ids, String key, String emoji, String text) {
        if (ids.containsKey(key)) out.append('\n').append(emoji).append(" <#").append(ids.get(key)).append("> ").append(text);
    }

    static String howToJoin(Map<String, String> ids, String address, String version) {
        String ask = ids.containsKey(Blueprint.CHAT) ? " Ask for it in <#" + ids.get(Blueprint.CHAT) + ">." : "";
        String where = address.isBlank() ? "**3.** Type in the server address." + ask + "\n"
                : "**3.** Copy this into **Server Address**:\n```\n" + address.replace("`", "") + "\n```\n";
        return "**1.** Start **Minecraft: Java Edition**" + (version == null || version.isBlank() ? "" : ", version **" + version + "**") + ".\n"
                + "**2.** Choose **Multiplayer**, then **Add Server**.\n"
                + where
                + "**4.** Press **Done**, then click the server twice to join.\n\n"
                + "Joined? Type `/link` here to connect your Minecraft and Discord accounts.";
    }

    static String tutorial(Map<String, String> ids, String name) {
        StringBuilder out = new StringBuilder("**").append(name).append("** is a Minecraft server and this Discord, connected by one bot.\n");
        line(out, ids, "how-to-join", "🧭", "how to get into the game");
        line(out, ids, Blueprint.CHAT, "💬", "what you write here is read in the game, and the other way round");
        line(out, ids, Blueprint.FIRST_VOICE, "🔊", "talk while you play");
        line(out, ids, "tickets", "🎫", "a problem? Open a ticket");
        return out.append("\n\n**Good commands**\n`/link` connects your Minecraft account\n`/players` shows who is playing\n`/help` shows everything else")
                .append("\n\n**Want a server like this one?**\nIt runs on Cubora, which is free and open source. It starts a Minecraft server on your own computer in a few clicks, with this bot inside.")
                .toString();
    }

    private String rulesText(String guildId) {
        if (rules.rules(guildId).isEmpty()) rules.set(guildId, String.join(RulesService.SEPARATOR, FIRST_RULES));
        return rules.page(guildId, null).text();
    }
}
