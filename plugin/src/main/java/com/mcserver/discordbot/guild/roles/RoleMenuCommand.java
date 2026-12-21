package com.mcserver.discordbot.guild.roles;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.RoleSafety;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.interactions.components.ActionRow;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import net.dv8tion.jda.api.interactions.components.selections.StringSelectMenu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Self-service role menus. Staff build a menu with {@code /rolemenu create} and {@code add}, then {@code post} it as
 * buttons or a select menu. Pressing a button toggles the role; a single-choice menu swaps it. The role must still
 * be in the menu and safe to hand out at the moment it is pressed.
 */
public class RoleMenuCommand implements BotCommand, SlashCapable, Interactions.Handler {

    public static final String KEY = "rolemenu";

    private final RoleMenuStore store;
    private final DiscordAudit audit;

    public RoleMenuCommand(RoleMenuStore store, DiscordAudit audit) {
        this.store = store;
        this.audit = audit;
    }

    @Override public String getName() { return "rolemenu"; }
    @Override public String getDescription() { return "Build button or select-menu self roles"; }
    @Override public String getUsage() { return "/rolemenu <create|add|remove|post|list|delete>"; }
    @Override public String getExample() { return "/rolemenu add menu:1 role:@Builder label:Builder"; }
    @Override public String getCategory() { return "Community"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        OptionData menu = new OptionData(OptionType.INTEGER, "menu", "Menu number from /rolemenu list", true);
        return Commands.slash("rolemenu", "Build button or select-menu self roles").addSubcommands(
                new SubcommandData("create", "Start a new role menu").addOptions(
                        new OptionData(OptionType.STRING, "title", "Title shown above the buttons", true).setMaxLength(100),
                        new OptionData(OptionType.BOOLEAN, "single", "Members may hold only one role from this menu", false)),
                new SubcommandData("add", "Add a role to a menu").addOptions(menu,
                        new OptionData(OptionType.ROLE, "role", "The role", true),
                        new OptionData(OptionType.STRING, "label", "Button text (default: role name)", false).setMaxLength(80)),
                new SubcommandData("remove", "Remove a role from a menu").addOptions(menu,
                        new OptionData(OptionType.ROLE, "role", "The role", true)),
                new SubcommandData("post", "Post or re-post a menu").addOptions(menu,
                        new OptionData(OptionType.CHANNEL, "channel", "Where to post (default: here)", false),
                        new OptionData(OptionType.STRING, "style", "buttons or select", false)
                                .addChoice("buttons", "buttons").addChoice("select", "select")),
                new SubcommandData("list", "Show the role menus"),
                new SubcommandData("delete", "Delete a menu (posted buttons stop working)").addOptions(menu));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || !Staff.isManager(member)) {
            Interactions.reply(event, "You need the Manage Server permission to use this command.");
            return;
        }
        String sub = event.getSubcommandName() == null ? "list" : event.getSubcommandName();
        if (sub.equals("create")) {
            String title = event.getOption("title", OptionMapping::getAsString);
            boolean single = Boolean.TRUE.equals(event.getOption("single", OptionMapping::getAsBoolean));
            long id = store.create(guild.getId(), title, single);
            audit.record(guild.getId(), member.getId(), "rolemenu.create", String.valueOf(id), title);
            Interactions.reply(event, "Created role menu #" + id + ". Add roles with `/rolemenu add menu:" + id + "`, then `/rolemenu post`.");
            return;
        }
        if (sub.equals("list")) {
            StringBuilder sb = new StringBuilder();
            for (RoleMenu m : store.list(guild.getId())) {
                sb.append("#").append(m.id()).append(" **").append(m.title()).append("**")
                        .append(m.exclusive() ? " (single choice)" : "").append(": ");
                List<String> roles = new ArrayList<>();
                m.roles().keySet().forEach(r -> roles.add("<@&" + r + ">"));
                sb.append(roles.isEmpty() ? "no roles yet" : String.join(", ", roles)).append('\n');
            }
            Interactions.reply(event, sb.isEmpty() ? "No role menus yet. Start one with /rolemenu create." : sb.toString());
            return;
        }
        Integer menuId = event.getOption("menu", OptionMapping::getAsInt);
        RoleMenu menu = menuId == null ? null : store.find(guild.getId(), menuId);
        if (menu == null) {
            Interactions.reply(event, "There is no role menu with that number here. See /rolemenu list.");
            return;
        }
        switch (sub) {
            case "add" -> {
                Role role = event.getOption("role", OptionMapping::getAsRole);
                String problem = RoleSafety.setupProblem(member, role);
                if (problem != null) {
                    Interactions.reply(event, problem);
                    return;
                }
                Map<String, String> roles = new LinkedHashMap<>(menu.roles());
                if (!roles.containsKey(role.getId()) && roles.size() >= RoleMenu.MAX_ROLES) {
                    Interactions.reply(event, "A menu holds at most " + RoleMenu.MAX_ROLES + " roles.");
                    return;
                }
                String label = event.getOption("label", role.getName(), OptionMapping::getAsString);
                roles.put(role.getId(), RoleMenu.cleanLabel(label));
                store.setRoles(guild.getId(), menu.id(), roles);
                audit.record(guild.getId(), member.getId(), "rolemenu.add", String.valueOf(menu.id()), role.getId());
                Interactions.reply(event, "Added " + role.getAsMention() + ". Run `/rolemenu post menu:" + menu.id() + "` to update the posted menu.");
            }
            case "remove" -> {
                Role role = event.getOption("role", OptionMapping::getAsRole);
                Map<String, String> roles = new LinkedHashMap<>(menu.roles());
                if (role == null || roles.remove(role.getId()) == null) {
                    Interactions.reply(event, "That role isn't in this menu.");
                    return;
                }
                store.setRoles(guild.getId(), menu.id(), roles);
                audit.record(guild.getId(), member.getId(), "rolemenu.remove", String.valueOf(menu.id()), role.getId());
                Interactions.reply(event, "Removed. Re-post the menu to update its buttons; the old button for it no longer works.");
            }
            case "post" -> post(event, guild, menu);
            case "delete" -> {
                store.delete(guild.getId(), menu.id());
                audit.record(guild.getId(), member.getId(), "rolemenu.delete", String.valueOf(menu.id()), menu.title());
                Interactions.reply(event, "Deleted role menu #" + menu.id() + ". Its posted buttons no longer do anything.");
            }
            default -> Interactions.reply(event, "Please pick a subcommand.");
        }
    }

    private void post(SlashCommandInteractionEvent event, Guild guild, RoleMenu menu) {
        if (menu.roles().isEmpty()) {
            Interactions.reply(event, "Add a role first with /rolemenu add.");
            return;
        }
        GuildChannel picked = event.getOption("channel", OptionMapping::getAsChannel);
        TextChannel channel = picked instanceof TextChannel t ? t : event.getChannel() instanceof TextChannel t2 ? t2 : null;
        if (channel == null || !channel.canTalk()) {
            Interactions.reply(event, "I can't post in that channel.");
            return;
        }
        boolean select = "select".equals(event.getOption("style", OptionMapping::getAsString));
        List<ActionRow> rows = new ArrayList<>();
        if (select) {
            StringSelectMenu.Builder b = StringSelectMenu.create(Interactions.id(KEY, "sel", menu.id()))
                    .setPlaceholder(menu.exclusive() ? "Pick a role" : "Pick roles (pick again to remove)")
                    .setMinValues(0).setMaxValues(menu.exclusive() ? 1 : menu.roles().size());
            menu.roles().forEach((id, label) -> b.addOption(label, id));
            rows.add(ActionRow.of(b.build()));
        } else {
            List<Button> buttons = new ArrayList<>();
            menu.roles().forEach((id, label) -> buttons.add(Button.secondary(Interactions.id(KEY, "btn", menu.id(), id), label)));
            for (int i = 0; i < buttons.size(); i += 5) rows.add(ActionRow.of(buttons.subList(i, Math.min(i + 5, buttons.size()))));
        }
        String text = menu.exclusive() ? "Pick one role. Picking another swaps it." : "Press a button to get the role; press again to remove it.";
        channel.sendMessageEmbeds(EmbedUtil.base().setTitle(menu.title()).setDescription(text).build())
                .setComponents(rows)
                .queue(msg -> {
                    store.setPosted(guild.getId(), menu.id(), channel.getId(), msg.getId());
                    audit.record(guild.getId(), event.getUser().getId(), "rolemenu.post", String.valueOf(menu.id()), channel.getId());
                    Interactions.reply(event, "Posted in " + channel.getAsMention() + ".");
                }, err -> Interactions.reply(event, "Couldn't post the menu: " + err.getMessage()));
    }

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        if (args.length < 3 || event.getGuild() == null || event.getMember() == null) return;
        RoleMenu menu = findMenu(event.getGuild(), args[1]);
        if (menu == null || !menu.roles().containsKey(args[2])) {
            Interactions.reply(event, "This role menu was changed or deleted. Ask the staff to post it again.");
            return;
        }
        Guild guild = event.getGuild();
        Member member = event.getMember();
        Role role = guild.getRoleById(args[2]);
        String problem = RoleSafety.problem(role);
        if (problem != null) {
            Interactions.reply(event, "That role can't be handed out right now: " + problem);
            return;
        }
        event.deferReply(true).queue();
        if (member.getRoles().contains(role)) {
            guild.removeRoleFromMember(member, role).reason("Role menu").queue(
                    ok -> event.getHook().sendMessage("Removed " + role.getName() + ".").queue(),
                    err -> event.getHook().sendMessage("Couldn't remove it: " + err.getMessage()).queue());
            return;
        }
        List<Role> remove = new ArrayList<>();
        for (String id : menu.toRemoveWhenPicking(role.getId(), member.getRoles().stream().map(Role::getId).toList())) {
            Role r = guild.getRoleById(id);
            if (r != null && RoleSafety.problem(r) == null) remove.add(r);
        }
        guild.modifyMemberRoles(member, List.of(role), remove).reason("Role menu").queue(
                ok -> event.getHook().sendMessage("You now have " + role.getName() + ".").queue(),
                err -> event.getHook().sendMessage("Couldn't give it: " + err.getMessage()).queue());
    }

    @Override
    public void select(StringSelectInteractionEvent event, String[] args) {
        if (args.length < 2 || event.getGuild() == null || event.getMember() == null) return;
        Guild guild = event.getGuild();
        Member member = event.getMember();
        RoleMenu menu = findMenu(guild, args[1]);
        if (menu == null) {
            Interactions.reply(event, "This role menu was deleted.");
            return;
        }
        List<String> picked = event.getValues();
        List<Role> add = new ArrayList<>();
        List<Role> remove = new ArrayList<>();
        // A select shows the full wanted state: picked menu roles are added, unpicked menu roles removed.
        for (String id : menu.roles().keySet()) {
            Role role = guild.getRoleById(id);
            if (role == null || RoleSafety.problem(role) != null) continue;
            boolean has = member.getRoles().contains(role);
            if (picked.contains(id) && !has) add.add(role);
            else if (!picked.contains(id) && has) remove.add(role);
        }
        if (menu.exclusive() && add.size() > 1) add = add.subList(0, 1);
        event.deferReply(true).queue();
        List<Role> finalAdd = add;
        guild.modifyMemberRoles(member, add, remove).reason("Role menu").queue(
                ok -> event.getHook().sendMessage("Updated your roles (" + finalAdd.size() + " added, " + remove.size() + " removed).").queue(),
                err -> event.getHook().sendMessage("Couldn't update your roles: " + err.getMessage()).queue());
    }

    private RoleMenu findMenu(Guild guild, String rawId) {
        try {
            return store.find(guild.getId(), Long.parseLong(rawId));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
