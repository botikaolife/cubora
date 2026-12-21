package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Role;
import com.mcserver.discordbot.commands.CommandContext;

import java.awt.Color;
import java.time.format.DateTimeFormatter;
import java.util.List;

public class RoleInfoCommand implements BotCommand {

    @Override public String getName() { return "roleinfo"; }
    @Override public String getDescription() { return "Show details about a role"; }
    @Override public String getUsage() { return "!roleinfo @role"; }
    @Override public String getExample() { return "!roleinfo @Member"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        List<Role> mentioned = event.getMentionedRoles();
        Role role;
        if (!mentioned.isEmpty()) {
            role = mentioned.get(0);
        } else if (args.length > 0) {
            List<Role> matches = event.getGuild().getRolesByName(String.join(" ", args), true);
            if (matches.isEmpty()) {
                event.replyPrivate("Couldn't find that role.");
                return;
            }
            role = matches.get(0);
        } else {
            event.replyPrivate("Please mention a role or give its name, e.g. `!roleinfo @Members`.");
            return;
        }

        Color color = role.getColor();
        String colorHex = color == null ? "None" : String.format("#%06X", color.getRGB() & 0xFFFFFF);

        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("Role Info — " + role.getName())
                .addField("ID", role.getId(), true)
                .addField("Color", colorHex, true)
                .addField("Position", String.valueOf(role.getPosition()), true)
                .addField("Members", String.valueOf(event.getGuild().getMembersWithRoles(role).size()), true)
                .addField("Mentionable", role.isMentionable() ? "Yes" : "No", true)
                .addField("Hoisted", role.isHoisted() ? "Yes" : "No", true)
                .addField("Created", role.getTimeCreated().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")), true);

        event.getChannel().sendMessageEmbeds(embed.build()).queue();
    }
}
