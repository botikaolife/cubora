package com.mcserver.discordbot.guild.verify;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.RoleSafety;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.interactions.components.ActionRow;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import net.dv8tion.jda.api.interactions.components.text.TextInput;
import net.dv8tion.jda.api.interactions.components.text.TextInputStyle;
import net.dv8tion.jda.api.interactions.modals.Modal;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Verification: staff post a panel with {@code /verify setup}; a member presses Verify and gets the verified role
 * (and loses the unverified role) once the server's checks pass: minimum account age, a linked Minecraft account,
 * and an optional sum to answer. Every press re-checks the role is still safe to hand out.
 */
public class VerifyCommand extends net.dv8tion.jda.api.hooks.ListenerAdapter implements BotCommand, SlashCapable, Interactions.Handler {

    public static final String KEY = "verify";

    private record Pending(String userId, int answer, long expires) { }

    private final com.mcserver.discordbot.guild.GuildModules modules;
    private final GuildConfig config;
    private final LinkStore links;
    private final DiscordAudit audit;
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    public VerifyCommand(com.mcserver.discordbot.guild.GuildModules modules, GuildConfig config, LinkStore links, DiscordAudit audit) {
        this.modules = modules;
        this.config = config;
        this.links = links;
        this.audit = audit;
    }

    @Override public String getName() { return "verify"; }
    @Override public String getDescription() { return "Set up the verify button and its checks"; }
    @Override public String getUsage() { return "/verify <setup|rules|status>"; }
    @Override public String getExample() { return "/verify setup role:@Member channel:#verify"; }
    @Override public String getCategory() { return "Community"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("verify", "Set up the verify button and its checks").addSubcommands(
                new SubcommandData("setup", "Post the verify panel and choose the role it gives").addOptions(
                        new OptionData(OptionType.ROLE, "role", "Role given to verified members", true),
                        new OptionData(OptionType.CHANNEL, "channel", "Where to post the panel (default: here)", false),
                        new OptionData(OptionType.ROLE, "unverified", "Role removed when a member verifies", false)),
                new SubcommandData("rules", "Change the checks a member must pass").addOptions(
                        new OptionData(OptionType.INTEGER, "min_account_days", "Discord account must be this many days old", false)
                                .setRequiredRange(0, 365),
                        new OptionData(OptionType.BOOLEAN, "require_linked", "Member must have linked a Minecraft account", false),
                        new OptionData(OptionType.BOOLEAN, "question", "Ask a small sum before verifying", false)),
                new SubcommandData("status", "Show the verification settings"));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        if (guild == null || !Staff.isManager(event.getMember())) {
            Interactions.reply(event, "You need the Manage Server permission to use this command.");
            return;
        }
        String sub = event.getSubcommandName();
        if ("setup".equals(sub)) setup(event, guild);
        else if ("rules".equals(sub)) rules(event, guild);
        else Interactions.reply(event, status(guild));
    }

    private void setup(SlashCommandInteractionEvent event, Guild guild) {
        Role role = event.getOption("role", OptionMapping::getAsRole);
        Role unverified = event.getOption("unverified", OptionMapping::getAsRole);
        String problem = RoleSafety.setupProblem(event.getMember(), role);
        if (problem == null && unverified != null) problem = RoleSafety.setupProblem(event.getMember(), unverified);
        if (problem != null) {
            Interactions.reply(event, problem);
            return;
        }
        GuildChannel picked = event.getOption("channel", OptionMapping::getAsChannel);
        TextChannel channel = picked instanceof TextChannel t ? t : event.getChannel() instanceof TextChannel t2 ? t2 : null;
        if (channel == null || !channel.canTalk()) {
            Interactions.reply(event, "I can't post in that channel. Pick a text channel I can send messages in.");
            return;
        }
        config.set(guild.getId(), VerifyRules.ROLE, role.getId());
        config.set(guild.getId(), VerifyRules.UNVERIFIED_ROLE, unverified == null ? "" : unverified.getId());
        channel.sendMessageEmbeds(EmbedUtil.base().setTitle("Verify to join " + guild.getName())
                        .setDescription("Press **Verify** to get access to the rest of the server.").build())
                .setActionRow(Button.success(Interactions.id(KEY, "press"), "Verify"))
                .queue(ok -> {
                    audit.record(guild.getId(), event.getUser().getId(), "verify.setup", role.getId(), channel.getId());
                    Interactions.reply(event, "Verify panel posted in " + channel.getAsMention() + ".\n" + status(guild));
                }, err -> Interactions.reply(event, "Couldn't post the panel: " + err.getMessage()));
    }

    private void rules(SlashCommandInteractionEvent event, Guild guild) {
        Integer days = event.getOption("min_account_days", OptionMapping::getAsInt);
        Boolean linked = event.getOption("require_linked", OptionMapping::getAsBoolean);
        Boolean question = event.getOption("question", OptionMapping::getAsBoolean);
        if (days != null) config.set(guild.getId(), VerifyRules.MIN_ACCOUNT_DAYS, String.valueOf(days));
        if (linked != null) config.setFlag(guild.getId(), VerifyRules.REQUIRE_LINKED, linked);
        if (question != null) config.setFlag(guild.getId(), VerifyRules.QUESTION, question);
        audit.record(guild.getId(), event.getUser().getId(), "verify.rules", "", status(guild));
        Interactions.reply(event, "Saved.\n" + status(guild));
    }

    private String status(Guild guild) {
        String g = guild.getId();
        String role = config.id(g, VerifyRules.ROLE);
        String un = config.id(g, VerifyRules.UNVERIFIED_ROLE);
        return "Verified role: " + (role.isEmpty() ? "not set (run /verify setup)" : "<@&" + role + ">")
                + "\nUnverified role: " + (un.isEmpty() ? "none" : "<@&" + un + ">")
                + "\nMinimum account age: " + config.number(g, VerifyRules.MIN_ACCOUNT_DAYS, 0, 0, 365) + " days"
                + "\nLinked Minecraft account required: " + (config.flag(g, VerifyRules.REQUIRE_LINKED, false) ? "yes" : "no")
                + "\nQuestion: " + (config.flag(g, VerifyRules.QUESTION, false) ? "yes" : "no");
    }

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        Member member = event.getMember();
        Guild guild = event.getGuild();
        if (member == null || guild == null) return;
        Role role = guild.getRoleById(config.id(guild.getId(), VerifyRules.ROLE));
        String problem = RoleSafety.problem(role);
        if (problem != null) {
            Interactions.reply(event, "Verification isn't working right now. Please tell the staff: " + problem);
            return;
        }
        long ageDays = Duration.between(member.getUser().getTimeCreated(), OffsetDateTime.now()).toDays();
        String refusal = VerifyRules.refusal(ageDays, config.number(guild.getId(), VerifyRules.MIN_ACCOUNT_DAYS, 0, 0, 365),
                links.getMinecraftNameByDiscordId(member.getId()) != null,
                config.flag(guild.getId(), VerifyRules.REQUIRE_LINKED, false), member.getRoles().contains(role));
        if (refusal != null) {
            Interactions.reply(event, refusal);
            return;
        }
        if (config.flag(guild.getId(), VerifyRules.QUESTION, false)) {
            long now = System.currentTimeMillis() / 1000;
            pending.values().removeIf(p -> p.expires() < now);
            VerifyRules.Question q = VerifyRules.question(random);
            String token = Long.toString(random.nextLong() & Long.MAX_VALUE, 36);
            pending.put(token, new Pending(member.getId(), q.answer(), now + VerifyRules.QUESTION_SECONDS));
            event.replyModal(Modal.create(Interactions.id(KEY, "answer", token), "Verification")
                    .addComponents(ActionRow.of(TextInput.create("answer", q.text(), TextInputStyle.SHORT)
                            .setRequired(true).setMaxLength(5).build()))
                    .build()).queue();
            return;
        }
        grant(event.getGuild(), member, role, event);
    }

    @Override
    public void modal(ModalInteractionEvent event, String[] args) {
        Member member = event.getMember();
        Guild guild = event.getGuild();
        if (member == null || guild == null || args.length < 2) return;
        Pending p = pending.remove(args[1]);
        if (p == null || p.expires() < System.currentTimeMillis() / 1000 || !p.userId().equals(member.getId())) {
            Interactions.reply(event, "That question expired. Please press Verify again.");
            return;
        }
        var answer = event.getValue("answer");
        if (!VerifyRules.correct(answer == null ? null : answer.getAsString(), p.answer())) {
            Interactions.reply(event, "That's not right. Please press Verify and try again.");
            return;
        }
        Role role = guild.getRoleById(config.id(guild.getId(), VerifyRules.ROLE));
        String problem = RoleSafety.problem(role);
        if (problem != null) {
            Interactions.reply(event, "Verification isn't working right now. Please tell the staff: " + problem);
            return;
        }
        grant(guild, member, role, event);
    }

    private void grant(Guild guild, Member member, Role role, net.dv8tion.jda.api.interactions.callbacks.IReplyCallback event) {
        event.deferReply(true).queue();
        guild.addRoleToMember(member, role).reason("Verified").queue(ok -> {
            Role un = guild.getRoleById(config.id(guild.getId(), VerifyRules.UNVERIFIED_ROLE));
            if (un != null && RoleSafety.problem(un) == null && member.getRoles().contains(un)) {
                guild.removeRoleFromMember(member, un).reason("Verified").queue(x -> { }, e -> { });
            }
            event.getHook().sendMessage("You're verified. Welcome!").queue();
        }, err -> event.getHook().sendMessage("Couldn't give you the role: " + err.getMessage() + ". Please tell the staff.").queue());
    }

    /** Gives new members the unverified role, when one is set, so they only see the verify channel. */
    @Override
    public void onGuildMemberJoin(net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent event) {
        Guild guild = event.getGuild();
        if (event.getUser().isBot() || !modules.isOn(guild.getId(), KEY)) return;
        Role un = guild.getRoleById(config.id(guild.getId(), VerifyRules.UNVERIFIED_ROLE));
        if (un == null || RoleSafety.problem(un) != null) return;
        guild.addRoleToMember(event.getMember(), un).reason("Not verified yet").queue(ok -> { }, err -> { });
    }
}
