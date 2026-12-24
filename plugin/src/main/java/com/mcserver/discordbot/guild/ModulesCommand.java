package com.mcserver.discordbot.guild;

import com.mcserver.discordbot.commands.AutoCompletes;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.ReplyPolicy;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * {@code /modules}: which Discord modules work in this server, switching them for this server only, the staff roles
 * the community modules trust, the least permissions the bot needs for each module (and which it is missing), and
 * the recent audit trail. Needs Manage Server, checked when the command runs.
 */
public class ModulesCommand implements BotCommand, SlashCapable, AutoCompletes {

    private final GuildModules modules;
    private final GuildConfig config;
    private final DiscordAudit audit;
    private final Runnable resync;

    /**
     * @param resync re-registers slash commands, so a module switched off here also loses its commands here
     */
    public ModulesCommand(GuildModules modules, GuildConfig config, DiscordAudit audit, Runnable resync) {
        this.modules = modules;
        this.config = config;
        this.audit = audit;
        this.resync = resync;
    }

    @Override public String getName() { return "modules"; }
    @Override public String getDescription() { return "Switch Discord modules for this server and check the bot's permissions"; }
    @Override public String getUsage() { return "/modules <list|enable|disable|permissions|staffrole|audit>"; }
    @Override public String getExample() { return "/modules disable module:giveaways"; }
    @Override public String getCategory() { return "Community"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        // Suggested while typing: there are more modules than the 25 fixed choices Discord allows.
        OptionData module = new OptionData(OptionType.STRING, "module", "The module; start typing its name", true, true);
        return Commands.slash("modules", "Switch Discord modules for this server and check the bot's permissions")
                .addSubcommands(
                        new SubcommandData("list", "Show every Discord module and whether it works here"),
                        new SubcommandData("enable", "Switch a module on in this server").addOptions(module),
                        new SubcommandData("disable", "Switch a module off in this server (its data is kept)").addOptions(module),
                        new SubcommandData("permissions", "Show the least permissions each module needs and what the bot lacks"),
                        new SubcommandData("staffrole", "Add or remove a role the community modules treat as staff")
                                .addOptions(new OptionData(OptionType.STRING, "action", "add, remove or clear", true)
                                                .addChoice("add", "add").addChoice("remove", "remove").addChoice("clear", "clear"),
                                        new OptionData(OptionType.ROLE, "role", "The role (not needed for clear)", false)),
                        new SubcommandData("audit", "Show the latest staff actions taken through the community modules"));
    }

    @Override
    public void complete(CommandAutoCompleteInteractionEvent event) {
        String typed = event.getFocusedOption().getValue();
        event.replyChoices(matching(typed).stream().map(id -> new Command.Choice(modules.displayName(id), id)).toList()).queue(ok -> { }, err -> { });
    }

    /** Module ids whose id or name contains what was typed, at most as many as Discord shows. */
    List<String> matching(String typed) {
        String wanted = typed.trim().toLowerCase(Locale.ROOT);
        return modules.modules().stream().filter(id -> id.contains(wanted) || modules.displayName(id).toLowerCase(Locale.ROOT).contains(wanted))
                .limit(OptionData.MAX_CHOICES).toList();
    }

    /** The module meant by an id or a name typed in full, or null. */
    String resolve(String text) {
        if (text == null) return null;
        String wanted = text.trim();
        for (String id : modules.modules()) if (id.equalsIgnoreCase(wanted) || modules.displayName(id).equalsIgnoreCase(wanted)) return id;
        return null;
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
        switch (sub) {
            case "enable", "disable" -> toggle(event, guild, sub.equals("enable"));
            case "permissions" -> permissions(event, guild);
            case "staffrole" -> staffRole(event, guild);
            case "audit" -> showAudit(event, guild);
            default -> list(event, guild);
        }
    }

    private void list(SlashCommandInteractionEvent event, Guild guild) {
        StringBuilder sb = new StringBuilder();
        for (String id : modules.modules()) {
            sb.append(modules.isOn(guild.getId(), id) ? "🟢 " : "⚪ ").append("**").append(modules.displayName(id))
                    .append("** `").append(id).append("`: ").append(modules.describe(guild.getId(), id)).append('\n');
        }
        String staff = Staff.staffRoleIds(guild.getId(), config).stream().map(r -> "<@&" + r + ">").collect(Collectors.joining(", "));
        EmbedBuilder embed = EmbedUtil.base().setTitle("Discord modules in " + guild.getName())
                .setDescription(sb.toString())
                .addField("Staff roles", staff.isEmpty() ? "none (Manage Server only)" : staff, false)
                .setFooter("/modules disable switches a module off here only; its data is kept.");
        event.replyEmbeds(embed.build()).setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.PERSONAL_RESULT)).queue();
    }

    private void toggle(SlashCommandInteractionEvent event, Guild guild, boolean on) {
        String id = resolve(event.getOption("module", OptionMapping::getAsString));
        if (id == null) {
            Interactions.reply(event, "Please pick a module from the list.");
            return;
        }
        modules.setAllowed(guild.getId(), id, on);
        audit.record(guild.getId(), event.getUser().getId(), on ? "module.enable" : "module.disable", id, "");
        resync.run();
        String note = on && !modules.runningGlobally(id)
                ? " It is still off for the whole plugin; the server owner turns it on with `/settings`, here or in Minecraft, or in the launcher."
                : "";
        Interactions.reply(event, (on ? "Switched on " : "Switched off ") + modules.displayName(id) + " in this server."
                + (on ? "" : " Nothing was deleted.") + note);
    }

    private void permissions(SlashCommandInteractionEvent event, Guild guild) {
        Set<Permission> has = EnumSet.copyOf(guild.getSelfMember().getPermissions());
        if (has.isEmpty()) has = EnumSet.noneOf(Permission.class);
        StringBuilder sb = new StringBuilder("The bot only needs these for modules that are on. Give them on the bot's role,"
                + " or per channel. With Administrator on the bot's role nothing else is needed.\n\n");
        for (CommunityModules.Def def : com.mcserver.discordbot.cross.CrossModules.withCommunity()) {
            if (!modules.isOn(guild.getId(), def.id())) continue;
            Set<Permission> missing = CommunityModules.missing(def.botPermissions(), has);
            sb.append(missing.isEmpty() ? "✅ " : "⚠️ ").append("**").append(def.name()).append("**: ")
                    .append(names(def.botPermissions()));
            if (!missing.isEmpty()) sb.append("\n  missing: ").append(names(missing));
            sb.append('\n');
        }
        if (has.contains(Permission.ADMINISTRATOR)) {
            sb.append("\nThe bot has Administrator, so nothing is missing.");
        }
        String text = sb.length() > 4000 ? sb.substring(0, 4000) : sb.toString();
        event.replyEmbeds(EmbedUtil.base().setTitle("Bot permissions").setDescription(text).build())
                .setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.PERSONAL_RESULT)).queue();
    }

    static String names(Set<Permission> perms) {
        return perms.stream().map(Permission::getName).collect(Collectors.joining(", "));
    }

    private void staffRole(SlashCommandInteractionEvent event, Guild guild) {
        String action = event.getOption("action", OptionMapping::getAsString);
        Role role = event.getOption("role", OptionMapping::getAsRole);
        List<String> ids = config.ids(guild.getId(), Staff.ROLES_KEY);
        if ("clear".equals(action)) {
            config.set(guild.getId(), Staff.ROLES_KEY, "");
        } else if (role == null) {
            Interactions.reply(event, "Please pick a role.");
            return;
        } else if ("add".equals(action)) {
            if (role.isPublicRole()) {
                Interactions.reply(event, "You can't make @everyone a staff role.");
                return;
            }
            if (!ids.contains(role.getId())) ids.add(role.getId());
            config.setIds(guild.getId(), Staff.ROLES_KEY, ids);
        } else {
            ids.remove(role.getId());
            config.setIds(guild.getId(), Staff.ROLES_KEY, ids);
        }
        audit.record(guild.getId(), event.getUser().getId(), "staffrole." + action, role == null ? "" : role.getId(), "");
        String now = Staff.staffRoleIds(guild.getId(), config).stream().map(r -> "<@&" + r + ">").collect(Collectors.joining(", "));
        Interactions.reply(event, "Staff roles: " + (now.isEmpty() ? "none" : now));
    }

    private void showAudit(SlashCommandInteractionEvent event, Guild guild) {
        List<DiscordAudit.Entry> entries = audit.recent(guild.getId(), 15);
        StringBuilder sb = new StringBuilder();
        for (DiscordAudit.Entry e : entries) {
            sb.append("<t:").append(e.createdAt()).append(":R> <@").append(e.actorId()).append("> `").append(e.action()).append('`');
            if (!e.target().isEmpty()) sb.append(" → ").append(e.target());
            if (!e.detail().isEmpty()) sb.append(": ").append(e.detail(), 0, Math.min(80, e.detail().length()));
            sb.append('\n');
        }
        event.replyEmbeds(EmbedUtil.base().setTitle("Recent staff actions")
                        .setDescription(sb.isEmpty() ? "Nothing recorded yet." : sb.toString())
                        .setTimestamp(Instant.now()).build())
                .setEphemeral(ReplyPolicy.isPrivate(ReplyPolicy.Surface.PERSONAL_RESULT)).queue();
    }
}
