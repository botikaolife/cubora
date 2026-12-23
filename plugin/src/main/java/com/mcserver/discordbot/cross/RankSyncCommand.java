package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.RoleSafety;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.bukkit.Bukkit;

import java.util.Locale;

/** {@code /ranksync}: the mappings. Every change can give something in Minecraft, so all of it needs the admin tier. */
public final class RankSyncCommand implements CrossCommand, SlashCapable {

    private final CrossContext ctx;
    private final RankSyncStore store;
    private final RankSync sync;

    public RankSyncCommand(CrossContext ctx, RankSyncStore store, RankSync sync) {
        this.ctx = ctx;
        this.store = store;
        this.sync = sync;
    }

    @Override public String getName() { return "ranksync"; }
    @Override public String getDescription() { return "Keep Minecraft ranks and teams in step with Discord roles"; }
    @Override public String getUsage() { return "/ranksync <add|remove|list|permission|sync>"; }
    @Override public String getExample() { return "/ranksync add kind:rank name:vip role:@VIP direction:both"; }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("ranksync", "Keep Minecraft ranks and teams in step with Discord roles").addSubcommands(
                new SubcommandData("add", "Connect a rank or a scoreboard team to a role").addOptions(
                        new OptionData(OptionType.STRING, "kind", "What to connect", true).addChoice("rank (ranks.yml)", "RANK").addChoice("scoreboard team", "TEAM"),
                        new OptionData(OptionType.STRING, "name", "The rank id or team name", true).setMaxLength(64),
                        new OptionData(OptionType.ROLE, "role", "The Discord role", true),
                        new OptionData(OptionType.STRING, "direction", "Which side decides", true)
                                .addChoice("Minecraft decides, Discord follows", "TO_DISCORD")
                                .addChoice("Discord decides, Minecraft follows", "TO_MINECRAFT")
                                .addChoice("both: the latest change counts", "BOTH")),
                new SubcommandData("remove", "Remove a connection (nobody loses a role)").addOptions(
                        new OptionData(OptionType.INTEGER, "id", "Number from /ranksync list", true).setMinValue(1)),
                new SubcommandData("list", "Show every connection and problem"),
                new SubcommandData("permission", "Let a role give a Minecraft permission from the allow list").addOptions(
                        new OptionData(OptionType.STRING, "action", "Add or remove", true).addChoice("add", "add").addChoice("remove", "remove"),
                        new OptionData(OptionType.ROLE, "role", "The Discord role", true),
                        new OptionData(OptionType.STRING, "permission", "Like minecord.homes.10", true).setMaxLength(80)),
                new SubcommandData("sync", "Check everyone online now"));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.RANKSYNC);
        if (guild == null) return;
        Member member = event.getMember();
        if (!ctx.tier(member).atLeast(Tier.ADMIN)) {
            Interactions.reply(event, CrossContext.needs(Tier.ADMIN));
            return;
        }
        String sub = event.getSubcommandName() == null ? "list" : event.getSubcommandName();
        switch (sub) {
            case "add" -> ctx.answer(event, () -> add(event, guild, member));
            case "remove" -> {
                long id = event.getOption("id", 0L, OptionMapping::getAsLong);
                boolean gone = store.remove(guild.getId(), id);
                if (gone) ctx.audit(guild, event.getUser(), "ranksync.remove", "#" + id, "");
                Interactions.reply(event, gone ? "Removed connection #" + id + ". Roles people already have stay; ranks it gave in Minecraft end within a minute."
                        : "There is no connection with that number here.");
            }
            case "permission" -> permission(event, guild);
            case "sync" -> {
                event.deferReply(true).queue(ok -> { }, err -> { });
                ctx.tasks.later(0, () -> {
                    try {
                        int n = sync.sync(null);
                        Interactions.reply(event, "Checked " + n + " online player" + (n == 1 ? "" : "s") + ". Offline players are checked when they join.");
                    } catch (RuntimeException e) {
                        Interactions.reply(event, "The Minecraft server didn't answer. Try again in a moment.");
                    }
                });
            }
            default -> list(event, guild);
        }
    }

    private CrossContext.Reply add(SlashCommandInteractionEvent event, Guild guild, Member member) {
        RankSyncStore.Kind kind = RankSyncStore.Kind.valueOf(event.getOption("kind", OptionMapping::getAsString));
        SyncRule.Direction direction = SyncRule.Direction.valueOf(event.getOption("direction", OptionMapping::getAsString));
        String key = event.getOption("name", OptionMapping::getAsString).trim();
        Role role = event.getOption("role", OptionMapping::getAsRole);
        if (role.isPublicRole()) return CrossContext.Reply.of("@everyone can't be connected.");
        if (direction != SyncRule.Direction.TO_MINECRAFT) {
            String problem = RoleSafety.setupProblem(member, role);
            if (problem != null) return CrossContext.Reply.of(problem);
        }
        if (kind == RankSyncStore.Kind.RANK) {
            var rank = ctx.game.ranks().all().find(key);
            if (rank.isEmpty()) return CrossContext.Reply.of("There is no rank `" + key + "` in ranks.yml.");
            if (rank.get().isDefault()) return CrossContext.Reply.of("That is the default rank; everyone has it.");
            key = rank.get().id().toLowerCase(Locale.ROOT);
        } else {
            String team = key;
            boolean exists = ctx.bridge.callSyncBlocking(() -> Bukkit.getScoreboardManager().getMainScoreboard().getTeam(team) != null);
            if (!exists) return CrossContext.Reply.of("There is no scoreboard team `" + key + "`. Make it with `/team add` in Minecraft.");
        }
        if (!store.add(guild.getId(), kind, key, role.getId(), direction)) {
            return CrossContext.Reply.of("That " + kind.name().toLowerCase(Locale.ROOT) + " or role is already connected here.");
        }
        ctx.audit(guild, event.getUser(), "ranksync.add", kind + " " + key, role.getName() + " " + direction);
        String note = switch (direction) {
            case TO_DISCORD -> "Minecraft decides: linked players without it lose the role when they are online.";
            case TO_MINECRAFT -> "Discord decides. Anyone who can hand out this role can now give this in Minecraft.";
            case BOTH -> "The latest change counts on both sides. Anyone who can hand out this role can now give this in Minecraft."
                    + (kind == RankSyncStore.Kind.RANK ? " A rank that your permissions plugin gives can only be taken away there." : "");
        };
        return CrossContext.Reply.of("Connected " + kind.name().toLowerCase(Locale.ROOT) + " `" + key + "` and " + role.getAsMention() + ".\n" + note);
    }

    private void permission(SlashCommandInteractionEvent event, Guild guild) {
        Role role = event.getOption("role", OptionMapping::getAsRole);
        String node = event.getOption("permission", OptionMapping::getAsString).trim().toLowerCase(Locale.ROOT);
        if ("remove".equals(event.getOption("action", OptionMapping::getAsString))) {
            boolean gone = store.removePermission(guild.getId(), role.getId(), node);
            if (gone) ctx.audit(guild, event.getUser(), "ranksync.permission-remove", role.getName(), node);
            Interactions.reply(event, gone ? "Removed. Online players lose it within a minute." : "That role doesn't give `" + node + "`.");
            return;
        }
        String problem = role.isPublicRole() ? "@everyone can't give permissions." : SyncRule.permissionProblem(node, ctx.game.settings().get("ranksync.permission-allow"));
        if (problem != null) {
            Interactions.reply(event, problem);
            return;
        }
        store.addPermission(guild.getId(), role.getId(), node);
        ctx.audit(guild, event.getUser(), "ranksync.permission-add", role.getName(), node);
        Interactions.reply(event, "Linked members with " + role.getAsMention() + " now get `" + node + "` while they play."
                + (ctx.setting("ranksync.permissions") ? "" : " Role permissions are switched off right now (`ranksync.permissions`)."));
    }

    private void list(SlashCommandInteractionEvent event, Guild guild) {
        StringBuilder sb = new StringBuilder();
        for (RankSyncStore.Mapping m : store.mappings(guild.getId())) {
            Role role = guild.getRoleById(m.roleId());
            String problem = role == null ? "the role was deleted" : m.direction() == SyncRule.Direction.TO_MINECRAFT ? null : RoleSafety.problem(role);
            if (problem == null && m.kind() == RankSyncStore.Kind.RANK && ctx.game.ranks().all().find(m.key()).isEmpty()) problem = "the rank is not in ranks.yml";
            String arrow = switch (m.direction()) {
                case TO_DISCORD -> "→";
                case TO_MINECRAFT -> "←";
                case BOTH -> "↔";
            };
            sb.append("#").append(m.id()).append(' ').append(m.kind().name().toLowerCase(Locale.ROOT)).append(" `").append(m.key()).append("` ")
                    .append(arrow).append(' ').append(role == null ? m.roleId() : role.getAsMention())
                    .append(problem == null ? "" : " ⚠️ " + problem).append('\n');
        }
        String allow = ctx.game.settings().get("ranksync.permission-allow");
        for (RankSyncStore.RolePermission rp : store.permissions()) {
            if (!rp.guildId().equals(guild.getId())) continue;
            sb.append("<@&").append(rp.roleId()).append("> gives `").append(rp.permission()).append('`')
                    .append(SyncRule.permissionProblem(rp.permission(), allow) == null ? "" : " ⚠️ no longer on the allow list, not given").append('\n');
        }
        Interactions.reply(event, sb.isEmpty() ? "Nothing is connected yet. Start with `/ranksync add`." : CrossContext.clip(sb.toString(), 1900));
    }
}
