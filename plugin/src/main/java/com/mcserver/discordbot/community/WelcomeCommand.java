package com.mcserver.discordbot.community;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.utils.FileUpload;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * {@code /welcome} and {@code /goodbye} - one class, registered twice. Turns the message on or off, picks the
 * channel, edits the text, switches between plain text and an embed, and shows a test message.
 */
public class WelcomeCommand implements BotCommand {

    private final String kind;
    private final CommunitySettings settings;
    private final MemberListener renderer;

    /** @param kind {@link CommunitySettings#WELCOME} or {@link CommunitySettings#GOODBYE} */
    public WelcomeCommand(String kind, CommunitySettings settings, MemberListener renderer) {
        this.kind = kind;
        this.settings = settings;
        this.renderer = renderer;
    }

    @Override public String getName() { return kind; }
    @Override public String getDescription() { return "Set up the " + kind + " message for new or leaving members"; }
    @Override public String getUsage() { return "!" + kind + " <status|on|off|channel|message|embed|plain|test|reset|linkhint|picture>"; }
    @Override public String getExample() { return "!" + kind + " channel #" + (kind.equals("welcome") ? "welcome" : "general"); }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (!ManageServerCheck.allowed(event)) return;
        Guild guild = event.getGuild();
        String action = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);

        switch (action) {
            case "status" -> status(event, guild);
            case "on" -> {
                CommunitySettings.Message cfg = settings.message(guild.getId(), kind);
                if (cfg.channelId().isBlank()) {
                    event.replyPrivate("Pick a channel first: `" + kind + " channel #channel`.");
                    return;
                }
                settings.setEnabled(guild.getId(), kind, true);
                event.replyPrivate("The " + kind + " message is **on**, posting in <#" + cfg.channelId() + ">.");
            }
            case "off" -> {
                settings.setEnabled(guild.getId(), kind, false);
                event.replyPrivate("The " + kind + " message is **off**.");
            }
            case "channel" -> {
                if (event.getMentionedTextChannels().isEmpty()) {
                    event.replyPrivate("Mention the channel: `" + kind + " channel #channel`.");
                    return;
                }
                TextChannel channel = event.getMentionedTextChannels().get(0);
                if (!channel.canTalk()) {
                    event.replyPrivate("I can't send messages in " + channel.getAsMention() + ". Give me access there first.");
                    return;
                }
                settings.setChannel(guild.getId(), kind, channel.getId());
                event.replyPrivate("The " + kind + " channel is now " + channel.getAsMention()
                        + (settings.message(guild.getId(), kind).enabled() ? "." : ". It is still off - use `" + kind + " on`."));
            }
            case "message" -> {
                String text = Arrays.stream(args).skip(1)
                        .filter(word -> !word.matches("<#\\d+>"))
                        .collect(Collectors.joining(" ")).trim();
                if (text.isEmpty()) {
                    event.replyPrivate("Write the message after `message`. Placeholders: " + placeholderHelp());
                    return;
                }
                if (text.length() > CommunitySettings.MAX_TEMPLATE_LENGTH) {
                    event.replyPrivate("That is too long (max " + CommunitySettings.MAX_TEMPLATE_LENGTH + " characters).");
                    return;
                }
                settings.setTemplate(guild.getId(), kind, text);
                event.replyPrivate("Saved. Try it with `" + kind + " test`.");
            }
            case "reset" -> {
                settings.resetTemplate(guild.getId(), kind);
                event.replyPrivate("The " + kind + " text is back to the default.");
            }
            case "embed" -> {
                settings.setEmbed(guild.getId(), kind, true);
                event.replyPrivate("The " + kind + " message will be posted as an **embed**.");
            }
            case "plain" -> {
                settings.setEmbed(guild.getId(), kind, false);
                event.replyPrivate("The " + kind + " message will be posted as **plain text**.");
            }
            case "linkhint" -> {
                boolean now = !settings.message(guild.getId(), kind).linkHint();
                settings.setLinkHint(guild.getId(), kind, now);
                event.replyPrivate("Account linking instructions under the " + kind + " message: **" + (now ? "on" : "off") + "**.");
            }
            case "picture" -> picture(event, guild, args);
            case "test" -> {
                CommunitySettings.Message cfg = settings.message(guild.getId(), kind);
                String preview = renderer.render(guild, event.getAuthor(), event.getMember(), cfg.template());
                event.replyPrivate(CommunityRules.fit(
                        "**Preview** (" + (cfg.embed() ? "embed" : "plain text") + "):\n" + preview));
            }
            default -> event.replyPrivate("Usage: `" + getUsage() + "`");
        }
    }

    private void picture(CommandContext event, Guild guild, String[] args) {
        if (!kind.equals(CommunitySettings.WELCOME)) {
            event.replyPrivate("Only the welcome message has a picture.");
            return;
        }
        String g = guild.getId();
        String word = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        if (word.equals("on") || word.equals("off")) {
            settings.setPicture(g, word.equals("on"));
            event.replyPrivate("The welcome picture is **" + word + "**.");
        } else if (WelcomePicture.STYLES.contains(word)) {
            settings.setPictureStyle(g, word);
            settings.setPicture(g, true);
            event.replyPrivate("Picture style: **" + word + "**."
                    + (word.equals(WelcomePicture.OWN) ? " Put your picture at `plugins/Minecord/welcome/background.png` on the server (960×360 fits best)." : "")
                    + " See it with `welcome picture preview`.");
        } else if (word.equals("title") && args.length > 2) {
            String title = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
            settings.setPictureTitle(g, title.length() > 40 ? title.substring(0, 40) : title);
            event.replyPrivate("Picture title saved. Only Latin letters, digits and simple signs are drawn.");
        } else if (word.equals("preview")) {
            MessageChannel channel = event.getChannel();
            renderer.picture(guild, event.getAuthor(), event.getMember())
                    .whenComplete((png, problem) -> {
                        if (problem != null) channel.sendMessage("The picture could not be drawn on this server.").queue(ok -> { }, e -> { });
                        else channel.sendFiles(FileUpload.fromData(png, "welcome.png")).queue(ok -> { }, e -> { });
                    });
            event.replyPrivate("Posting a preview in this channel.");
        } else {
            CommunitySettings.Picture now = settings.picture(g);
            event.replyPrivate("Welcome picture: " + (now.enabled() ? "on" : "off") + ", style " + now.style() + ", title \"" + now.title()
                    + "\"\nUse `welcome picture <on|off|preview|title some words|" + String.join("|", WelcomePicture.STYLES) + ">`.");
        }
    }

    private void status(CommandContext event, Guild guild) {
        CommunitySettings.Message cfg = settings.message(guild.getId(), kind);
        event.replyPrivate(CommunityRules.fit("**" + kind + "**: " + (cfg.enabled() ? "on" : "off")
                + "\nChannel: " + (cfg.channelId().isBlank() ? "not set" : "<#" + cfg.channelId() + ">")
                + "\nStyle: " + (cfg.embed() ? "embed" : "plain text")
                + (kind.equals(CommunitySettings.WELCOME) ? "\nLinking instructions: " + (cfg.linkHint() ? "on" : "off") : "")
                + "\nText: " + cfg.template()
                + "\nPlaceholders: " + placeholderHelp()));
    }

    private static String placeholderHelp() {
        return "`{mention}` `{name}` `{username}` `{server}` `{count}` `{minecraft}` (use `\\n` for a new line)";
    }
}
