package com.mcserver.discordbot.guild.profile;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.ReplyPolicy;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.LevelingStore;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.util.EnumSet;
import java.util.function.Predicate;

/**
 * Community profiles: level and XP (when leveling runs), when the member joined, their bio and, only if they allow
 * it, their linked Minecraft name. Nothing staff-only (warnings, cases) is ever shown here.
 */
public class ProfileCommand implements BotCommand, SlashCapable {

    private final ProfileStore store;
    private final LevelingStore levels;
    private final LinkStore links;
    private final Predicate<String> levelingOn;

    public ProfileCommand(ProfileStore store, LevelingStore levels, LinkStore links, Predicate<String> levelingOn) {
        this.store = store;
        this.levels = levels;
        this.links = links;
        this.levelingOn = levelingOn;
    }

    @Override public String getName() { return "profile"; }
    @Override public String getDescription() { return "Show a community profile, or edit your own bio and privacy"; }
    @Override public String getUsage() { return "/profile <view|bio|minecraft>"; }
    @Override public String getExample() { return "/profile view user:@Alex"; }
    @Override public String getCategory() { return "Community"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("profile", "Show a community profile, or edit your own bio and privacy").addSubcommands(
                new SubcommandData("view", "Show a profile").addOptions(
                        new OptionData(OptionType.USER, "user", "Whose profile (default: yours)", false)),
                new SubcommandData("bio", "Set the bio on your profile (empty clears it)").addOptions(
                        new OptionData(OptionType.STRING, "text", "Your bio", false).setMaxLength(ProfileStore.MAX_BIO)),
                new SubcommandData("minecraft", "Show or hide your linked Minecraft name on your profile").addOptions(
                        new OptionData(OptionType.BOOLEAN, "show", "Show it", true)));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        if (guild == null) return;
        String sub = event.getSubcommandName() == null ? "view" : event.getSubcommandName();
        String me = event.getUser().getId();
        switch (sub) {
            case "bio" -> {
                store.setBio(guild.getId(), me, event.getOption("text", "", OptionMapping::getAsString));
                Interactions.reply(event, "Your bio was saved.");
            }
            case "minecraft" -> {
                boolean show = Boolean.TRUE.equals(event.getOption("show", OptionMapping::getAsBoolean));
                store.setShowMinecraft(guild.getId(), me, show);
                Interactions.reply(event, show ? "Your Minecraft name is shown on your profile." : "Your Minecraft name is hidden.");
            }
            default -> {
                User user = event.getOption("user", event.getUser(), OptionMapping::getAsUser);
                Member member = guild.getMember(user);
                event.replyEmbeds(card(guild, user, member).build())
                        .setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
                        .setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.INFO_PANEL)).queue();
            }
        }
    }

    private EmbedBuilder card(Guild guild, User user, Member member) {
        ProfileStore.Profile profile = store.get(guild.getId(), user.getId());
        EmbedBuilder e = EmbedUtil.base().setTitle(member != null ? member.getEffectiveName() : user.getName())
                .setThumbnail(user.getEffectiveAvatarUrl());
        if (!profile.bio().isEmpty()) e.setDescription(profile.bio());
        if (levelingOn.test(guild.getId())) {
            long xp = levels.getXp(guild.getId(), user.getId());
            e.addField("Level", String.valueOf(LevelingStore.levelFromXp(xp)), true).addField("XP", String.valueOf(xp), true);
        }
        if (member != null) e.addField("Joined", "<t:" + member.getTimeJoined().toEpochSecond() + ":D>", true);
        e.addField("Account created", "<t:" + user.getTimeCreated().toEpochSecond() + ":D>", true);
        if (profile.showMinecraft()) {
            String mc = links.getMinecraftNameByDiscordId(user.getId());
            if (mc != null) e.addField("Minecraft", mc, true);
        }
        return e;
    }
}
