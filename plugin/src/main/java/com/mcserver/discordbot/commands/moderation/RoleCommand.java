package com.mcserver.discordbot.commands.moderation;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.ModerationUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import com.mcserver.discordbot.commands.CommandContext;

import java.util.List;

public class RoleCommand implements BotCommand {

    @Override public String getName() { return "role"; }
    @Override public String getDescription() { return "Add or remove a role from a member"; }
    @Override public String getUsage() { return "!role <add|remove> @user <role name>"; }
    @Override public String getExample() { return "!role add @Steve Member"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        Member author = event.getMember();
        if (author == null || !author.hasPermission(Permission.MANAGE_ROLES)) {
            event.replyPrivate("You don't have permission to use this command.");
            return;
        }

        if (args.length < 3 || !(args[0].equalsIgnoreCase("add") || args[0].equalsIgnoreCase("remove"))) {
            event.replyPrivate("Usage: `" + getUsage() + "`");
            return;
        }

        List<Member> mentioned = event.getMentionedMembers();
        if (mentioned.isEmpty()) {
            event.replyPrivate("Please mention a valid member.");
            return;
        }
        Member target = mentioned.get(0);

        String roleName = String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length));
        List<Role> matches = !event.getMentionedRoles().isEmpty()
                ? List.of(event.getMentionedRoles().get(0))
                : event.getGuild().getRolesByName(roleName, true);
        if (matches.isEmpty()) {
            event.replyPrivate("Couldn't find a role named `" + roleName + "`.");
            return;
        }
        Role role = matches.get(0);
        String roleProblem = com.mcserver.discordbot.modcmd.ModHierarchy.roleProblem(
                role.getName(), matches.size(), role.isPublicRole(), role.isManaged());
        if (roleProblem != null) {
            event.replyPrivate(roleProblem);
            return;
        }

        if (!author.hasPermission(Permission.ADMINISTRATOR) && !author.canInteract(role)) {
            event.replyPrivate("You can't manage a role at or above your own highest role.");
            return;
        }
        if (!event.getGuild().getSelfMember().canInteract(role)) {
            event.replyPrivate("I can't manage that role — it's at or above my highest role.");
            return;
        }

        // Changing someone else's roles follows the same hierarchy rules as the other actions.
        if (!target.getId().equals(author.getId()) && !ModerationUtil.canModerate(event, author, target)) return;
        boolean add = args[0].equalsIgnoreCase("add");
        if (add == target.getRoles().contains(role)) {
            event.replyPrivate(target.getAsMention() + (add ? " already has" : " doesn't have") + " that role.");
            return;
        }

        var action = add ? event.getGuild().addRoleToMember(target, role) : event.getGuild().removeRoleFromMember(target, role);
        action.queue(unused -> {
            EmbedBuilder embed = EmbedUtil.base().setDescription(
                    (add ? "Added" : "Removed") + " role **" + role.getName() + "** " + (add ? "to " : "from ") + target.getAsMention() + ".");
            event.getChannel().sendMessageEmbeds(embed.build()).queue();
        }, error -> ModerationUtil.reportFailure(event, error));
    }
}
