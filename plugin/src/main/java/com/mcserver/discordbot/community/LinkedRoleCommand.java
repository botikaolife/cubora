package com.mcserver.discordbot.community;

import net.dv8tion.jda.api.entities.Member;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.linking.LinkedRoleService;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;

import java.util.List;
import java.util.Locale;

/**
 * {@code /linkedrole} - shows, sets, creates or removes the role given to members who linked their Minecraft
 * account, and {@code sync} hands it to everyone who is already linked.
 */
public class LinkedRoleCommand implements BotCommand {

    public static final String SETTING_KEY = "linked.role-id";
    private static final String DEFAULT_NAME = "Linked";

    private final SettingsStore settings;
    private final LinkedRoleService service;
    private final LinkStore linkStore;

    public LinkedRoleCommand(SettingsStore settings, LinkedRoleService service, LinkStore linkStore) {
        this.settings = settings;
        this.service = service;
        this.linkStore = linkStore;
    }

    @Override public String getName() { return "linkedrole"; }
    @Override public String getDescription() { return "Manage the role given to members who linked their Minecraft account"; }
    @Override public String getUsage() { return "!linkedrole <status|set|off|create|sync> [@role]"; }
    @Override public String getExample() { return "!linkedrole create"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (!ManageServerCheck.allowed(event)) return;
        Guild guild = event.getGuild();
        String action = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);

        switch (action) {
            case "status" -> {
                Role role = service.resolve(guild);
                if (role == null) {
                    event.replyPrivate("No Linked role is set. Use `linkedrole create` or `linkedrole set @role`.");
                    return;
                }
                String problem = LinkedRoleService.problem(guild, role);
                event.replyPrivate("The Linked role is " + role.getAsMention() + "."
                        + (problem == null ? "" : "\n⚠️ I can't hand it out: " + problem + "."));
            }
            case "set" -> {
                if (event.getMentionedRoles().isEmpty()) {
                    event.replyPrivate("Mention the role: `linkedrole set @role`.");
                    return;
                }
                Role role = event.getMentionedRoles().get(0);
                String problem = LinkedRoleService.problem(guild, role);
                if (problem == null) {
                    Member invoker = event.getMember();
                    problem = CommunityRules.assignProblem(
                            invoker.hasPermission(Permission.MANAGE_ROLES), invoker.canInteract(role));
                }
                if (problem != null) {
                    event.replyPrivate("I can't hand out " + role.getName() + ": " + problem + ".");
                    return;
                }
                settings.set(guild.getId(), SETTING_KEY, role.getId());
                event.replyPrivate("The Linked role is now " + role.getAsMention() + ". Run `linkedrole sync` to give it to people who already linked.");
            }
            case "off" -> {
                settings.set(guild.getId(), SETTING_KEY, "");
                event.replyPrivate("No Linked role from now on. The role itself was not deleted. (A role set in config.yml applies again if that file has one.)");
            }
            case "create" -> {
                if (!guild.getSelfMember().hasPermission(Permission.MANAGE_ROLES)) {
                    event.replyPrivate("I need the Manage Roles permission to create a role.");
                    return;
                }
                List<Role> existing = guild.getRolesByName(DEFAULT_NAME, true);
                if (!existing.isEmpty()) {
                    event.replyPrivate("A role called **" + DEFAULT_NAME + "** already exists. Use `linkedrole set @" + DEFAULT_NAME + "` to use it.");
                    return;
                }
                // Answer now: a slash command's placeholder is removed as soon as execute() returns, so the result is a second message.
                event.replyPrivate("Creating the role...");
                guild.createRole().setName(DEFAULT_NAME).setColor(0x2ecc71).setHoisted(false).setMentionable(false).queue(
                        role -> {
                            settings.set(guild.getId(), SETTING_KEY, role.getId());
                            event.replyPrivate("Created " + role.getAsMention() + " and set it as the Linked role. Run `linkedrole sync` to give it to people who already linked.");
                        },
                        err -> event.replyPrivate("Discord refused to create the role: " + err.getMessage()));
            }
            case "sync" -> {
                Role role = service.resolve(guild);
                if (role == null) {
                    event.replyPrivate("Set a Linked role first.");
                    return;
                }
                String problem = LinkedRoleService.problem(guild, role);
                if (problem != null) {
                    event.replyPrivate("I can't hand out " + role.getName() + ": " + problem + ".");
                    return;
                }
                int queued = service.syncAll(guild, linkStore.allLinkedDiscordIds());
                event.replyPrivate("Giving " + role.getAsMention() + " to the " + queued + " linked account(s) in this server. Members who aren't here are skipped.");
            }
            default -> event.replyPrivate("Usage: `" + getUsage() + "`");
        }
    }
}
