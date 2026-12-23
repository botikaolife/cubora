package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.game.ops.PersonalData;
import com.mcserver.discordbot.game.ops.PrivacyModule;
import com.mcserver.discordbot.guild.Interactions;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.utils.FileUpload;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** {@code /mydata}: everyone sees, copies or asks to delete their own data. Also brings copies that were asked for in Minecraft. */
public final class MyDataCommand implements CrossCommand, SlashCapable, PrivacyModule.Courier {

    private final CrossContext ctx;

    MyDataCommand(CrossContext ctx) {
        this.ctx = ctx;
    }

    @Override public String getName() { return "mydata"; }
    @Override public String getDescription() { return "See, copy or delete what this bot and the Minecraft server store about you"; }
    @Override public String getUsage() { return "/mydata <show|export|delete|cancel>"; }
    @Override public String getExample() { return "/mydata show"; }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("mydata", getDescription()).addSubcommands(
                new SubcommandData("show", "What is stored about you"),
                new SubcommandData("export", "Get a copy as a file only you can see"),
                new SubcommandData("delete", "Ask the staff to delete your data").addOptions(
                        new OptionData(OptionType.BOOLEAN, "sure", "Money, homes, levels and more are gone for good", true)),
                new SubcommandData("cancel", "Take your request to delete back"));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.MYDATA);
        if (guild == null) return;
        if (!ctx.running("privacy")) {
            Interactions.reply(event, "That is switched off on the Minecraft server. Ask the staff.");
            return;
        }
        PrivacyModule privacy = ctx.game.ops().privacy;
        User user = event.getUser();
        String sub = event.getSubcommandName() == null ? "show" : event.getSubcommandName();
        if (sub.equals("export")) {
            export(event, privacy, user);
            return;
        }
        boolean sure = event.getOption("sure", false, OptionMapping::getAsBoolean);
        ctx.answer(event, () -> CrossContext.Reply.of(BridgeFormat.escapeMarkdown(switch (sub) {
            case "delete" -> sure ? privacy.askDeletion(person(user)) : "Nothing was asked. Choose True for sure when you really want it.";
            case "cancel" -> privacy.withdraw(person(user));
            default -> privacy.overview(person(user));
        })));
    }

    private void export(SlashCommandInteractionEvent event, PrivacyModule privacy, User user) {
        event.deferReply(true).queue(ok -> { }, err -> { });
        ctx.run(() -> {
            try {
                PrivacyModule.Copy c = privacy.copy(person(user));
                if (c.problem() != null) Interactions.reply(event, c.problem());
                else event.getHook().sendFiles(file(c.fileName(), c.content())).setEphemeral(true).queue(ok -> ctx.run(() -> privacy.delivered(c.request())), err -> { });
            } catch (RuntimeException e) {
                ctx.warn.accept("A copy of someone's data could not be made: " + e.getMessage());
                Interactions.reply(event, "That did not work. Ask the staff.");
            }
        });
    }

    /** The linked player, or someone who is only on Discord. */
    private PersonalData.Person person(User user) {
        CrossContext.Person p = ctx.byDiscord(user.getId());
        return new PersonalData.Person(p == null ? null : p.uuid(), p == null ? user.getName() : p.name(), user.getId());
    }

    private static FileUpload file(String name, String content) {
        return FileUpload.fromData(content.getBytes(StandardCharsets.UTF_8), name);
    }

    @Override
    public void send(String discordId, String fileName, String content, Consumer<Boolean> done) {
        JDA jda = ctx.connected();
        if (jda == null) {
            done.accept(false);
            return;
        }
        jda.retrieveUserById(discordId).queue(user -> user.openPrivateChannel().queue(dm -> dm.sendMessage("Here is the copy of your data that you asked for in Minecraft.")
                .addFiles(file(fileName, content)).queue(ok -> done.accept(true), err -> done.accept(false)), err -> done.accept(false)), err -> done.accept(false));
    }
}
