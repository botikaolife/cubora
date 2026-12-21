package com.mcserver.discordbot.community;

import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.Permission;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.linking.LinkedRoleService;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.User;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** {@code /autorole} - the role new members (and optionally bots) get automatically. */
public class AutoRoleCommand implements BotCommand {

    private final CommunitySettings settings;

    public AutoRoleCommand(CommunitySettings settings) {
        this.settings = settings;
    }

    @Override public String getName() { return "autorole"; }
    @Override public String getDescription() { return "Give new members (and optionally bots) a role automatically"; }
    @Override public String getUsage() { return "!autorole <status|on|off|member|bot|nobot|exclude|include> [@role|@user]"; }
    @Override public String getExample() { return "!autorole member @Member"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (!ManageServerCheck.allowed(event)) return;
        Guild guild = event.getGuild();
        String id = guild.getId();
        String action = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);

        switch (action) {
            case "status" -> {
                CommunitySettings.AutoRole cfg = settings.autoRole(id);
                event.replyPrivate(CommunityRules.fit("**Autorole**: " + (cfg.enabled() ? "on" : "off")
                        + "\nMember role: " + role(cfg.memberRoleId())
                        + "\nBot role: " + role(cfg.botRoleId())
                        + "\nExcluded users: " + (cfg.excludedUserIds().isEmpty() ? "none"
                        : String.join(", ", cfg.excludedUserIds().stream().map(u -> "<@" + u + ">").toList()))));
            }
            case "on" -> {
                if (settings.autoRole(id).memberRoleId().isBlank() && settings.autoRole(id).botRoleId().isBlank()) {
                    event.replyPrivate("Pick a role first: `autorole member @role`.");
                    return;
                }
                settings.setAutoRoleEnabled(id, true);
                event.replyPrivate("Autorole is **on**. Members who are still in membership screening get it once they pass.");
            }
            case "off" -> {
                settings.setAutoRoleEnabled(id, false);
                event.replyPrivate("Autorole is **off**.");
            }
            case "member", "bot" -> {
                if (event.getMentionedRoles().isEmpty()) {
                    event.replyPrivate("Mention the role: `autorole " + action + " @role`.");
                    return;
                }
                Role target = event.getMentionedRoles().get(0);
                String problem = LinkedRoleService.problem(guild, target);
                if (problem == null) {
                    Member invoker = event.getMember();
                    problem = CommunityRules.assignProblem(
                            invoker.hasPermission(Permission.MANAGE_ROLES), invoker.canInteract(target));
                }
                if (problem != null) {
                    event.replyPrivate("I can't hand out " + target.getName() + ": " + problem + ".");
                    return;
                }
                if (action.equals("member")) settings.setMemberRole(id, target.getId());
                else settings.setBotRole(id, target.getId());
                event.replyPrivate("The " + action + " role is now " + target.getAsMention()
                        + (settings.autoRole(id).enabled() ? "." : ". Autorole is still off - use `autorole on`."));
            }
            case "nobot" -> {
                settings.setBotRole(id, "");
                event.replyPrivate("Bots no longer get a role automatically.");
            }
            case "exclude", "include" -> {
                if (event.getMentionedUsers().isEmpty()) {
                    event.replyPrivate("Mention the member: `autorole " + action + " @user`.");
                    return;
                }
                User target = event.getMentionedUsers().get(0);
                Set<String> excluded = new LinkedHashSet<>(settings.autoRole(id).excludedUserIds());
                if (action.equals("exclude")) excluded.add(target.getId());
                else excluded.remove(target.getId());
                settings.setExcluded(id, excluded);
                event.replyPrivate(target.getAsMention() + (action.equals("exclude")
                        ? " will never get the autorole." : " can get the autorole again."));
            }
            default -> event.replyPrivate("Usage: `" + getUsage() + "`");
        }
    }

    private static String role(String roleId) {
        return roleId == null || roleId.isBlank() ? "not set" : "<@&" + roleId + ">";
    }
}
