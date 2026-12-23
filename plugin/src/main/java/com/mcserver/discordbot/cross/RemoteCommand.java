package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.game.mod.ModCommands;
import com.mcserver.discordbot.game.mod.ModService;
import com.mcserver.discordbot.game.mod.ModView;
import com.mcserver.discordbot.game.mod.PunishRules;
import com.mcserver.discordbot.game.mod.Sanction;
import com.mcserver.discordbot.game.staff.StaffRules;
import com.mcserver.discordbot.game.staff.WhitelistStore;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.guild.Interactions;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * {@code /remote}: selected Minecraft staff actions from Discord. Each needs a staff tier from {@code server-admin} in
 * config.yml, a linked account (unless the owner lifts that), and is written to both audit trails. Bans, op and
 * console access are not here; bans are {@code /mcban} or {@code /modsync}.
 */
public final class RemoteCommand implements CrossCommand, SlashCapable, Interactions.Handler {

    public static final String KEY = "remote";

    /** Player actions with the least tier for each. */
    enum Action {
        KICK(Tier.ADMIN), MUTE(Tier.ADMIN), UNMUTE(Tier.ADMIN), WARN(Tier.HELPER), FREEZE(Tier.ADMIN), UNFREEZE(Tier.ADMIN), MESSAGE(Tier.HELPER);

        final Tier tier;

        Action(Tier tier) {
            this.tier = tier;
        }

        /** Actions on someone who must be on the server now. */
        boolean needsOnline() {
            return this == KICK || this == FREEZE || this == MESSAGE;
        }

        boolean punishes() {
            return this == KICK || this == MUTE || this == WARN || this == FREEZE;
        }
    }

    private final CrossContext ctx;
    private final Confirmations<Boolean> maintenance = new Confirmations<>();

    public RemoteCommand(CrossContext ctx) {
        this.ctx = ctx;
    }

    @Override public String getName() { return "remote"; }
    @Override public String getDescription() { return "Staff: maintenance, announcements, whitelist and player actions in Minecraft"; }
    @Override public String getUsage() { return "/remote <maintenance|announce|whitelist|player>"; }
    @Override public String getExample() { return "/remote player action:kick player:Steve reason:AFK farm"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public CommandData getSlashData() {
        OptionData action = new OptionData(OptionType.STRING, "action", "What to do", true);
        for (Action a : Action.values()) action.addChoice(a.name().toLowerCase(Locale.ROOT), a.name());
        return Commands.slash("remote", "Staff: maintenance, announcements, whitelist and player actions in Minecraft").addSubcommands(
                new SubcommandData("maintenance", "Let only staff join, or open the server again").addOptions(
                        new OptionData(OptionType.BOOLEAN, "on", "Leave empty to see the state", false)),
                new SubcommandData("announce", "Show a message to everyone on the Minecraft server").addOptions(
                        new OptionData(OptionType.STRING, "text", "The message", true).setMaxLength(200),
                        new OptionData(OptionType.STRING, "style", "Where it appears (default: chat)", false)
                                .addChoice("chat", "chat").addChoice("title", "title").addChoice("above the hotbar", "actionbar")),
                new SubcommandData("whitelist", "Decide whitelist requests"),
                new SubcommandData("player", "Kick, mute, warn, freeze or message a player").addOptions(action,
                        new OptionData(OptionType.STRING, "player", "The Minecraft name", false).setMaxLength(40),
                        new OptionData(OptionType.USER, "user", "Or a linked Discord member", false),
                        new OptionData(OptionType.STRING, "reason", "The reason, or the message", false).setMaxLength(200),
                        new OptionData(OptionType.STRING, "length", "For a mute: 30m, 12h, 7d or perm (default 1h)", false).setMaxLength(10)));
    }

    /** Why this person may not do it, or null. Checked for every command and again for every button. */
    private String denied(Member member, User user, String toggle, Tier tier) {
        if (!ctx.setting("remote." + toggle)) return "That is switched off by the server owner (`remote." + toggle + "`).";
        if (!ctx.tier(member).atLeast(tier)) return CrossContext.needs(tier);
        if (ctx.setting("remote.require-link") && ctx.links.getUuidByDiscordId(user.getId()) == null) {
            return "Link your Minecraft account with `/link` first, so your actions are recorded under your name.";
        }
        return null;
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.REMOTE);
        if (guild == null) return;
        Member member = event.getMember();
        String sub = event.getSubcommandName() == null ? "" : event.getSubcommandName();
        ctx.answer(event, () -> switch (sub) {
            case "maintenance" -> maintenance(event, member);
            case "announce" -> announce(event, guild, member);
            case "whitelist" -> whitelist(member, event.getUser());
            default -> player(event, guild, member);
        });
    }

    // ---- maintenance ---------------------------------------------------------------------------------------------------

    private CrossContext.Reply maintenance(SlashCommandInteractionEvent event, Member member) {
        String denied = denied(member, event.getUser(), "maintenance", Tier.ADMIN);
        if (denied != null) return CrossContext.Reply.of(denied);
        if (!ctx.running("staff")) return CrossContext.Reply.of("The staff tools module is off in Minecraft, so maintenance can't be used.");
        boolean now = ctx.setting("staff.maintenance-mode");
        Boolean want = event.getOption("on", OptionMapping::getAsBoolean);
        if (want == null || want == now) return CrossContext.Reply.of("Maintenance is " + (want == null ? "" : "already ") + (now ? "on" : "off") + ".");
        String token = maintenance.ask(event.getUser().getId(), want);
        return new CrossContext.Reply(want ? "Start maintenance? Everyone without the bypass permission is disconnected and can't join."
                : "End maintenance? Everyone can join again.", null, List.of(
                Button.danger(Interactions.id(KEY, "maint", token), want ? "Start maintenance" : "End maintenance")));
    }

    // ---- announcement --------------------------------------------------------------------------------------------------

    private CrossContext.Reply announce(SlashCommandInteractionEvent event, Guild guild, Member member) {
        String denied = denied(member, event.getUser(), "announce", Tier.HELPER);
        if (denied != null) return CrossContext.Reply.of(denied);
        String text = ChatBridge.sanitizeForMinecraft(event.getOption("text", OptionMapping::getAsString), 200);
        if (text.isBlank()) return CrossContext.Reply.of("There is nothing to show in that text.");
        String style = event.getOption("style", "chat", OptionMapping::getAsString);
        int players = ctx.bridge.callSyncBlocking(() -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                switch (style) {
                    case "title" -> p.sendTitle("\u00a7eAnnouncement", "\u00a7f" + text, 10, 100, 20);
                    case "actionbar" -> p.sendActionBar(Component.text(text));
                    default -> p.sendMessage("\u00a76[Announcement] \u00a7f" + text);
                }
            }
            return Bukkit.getOnlinePlayers().size();
        });
        ctx.audit(guild, event.getUser(), "remote.announce", style, text);
        return CrossContext.Reply.of("Shown to " + players + " player" + (players == 1 ? "" : "s") + ".");
    }

    // ---- whitelist -----------------------------------------------------------------------------------------------------

    private CrossContext.Reply whitelist(Member member, User user) {
        String denied = denied(member, user, "whitelist", Tier.ADMIN);
        if (denied != null) return CrossContext.Reply.of(denied);
        List<WhitelistStore.Request> open = ctx.game.whitelist().pending();
        if (open.isEmpty()) return CrossContext.Reply.of("No whitelist requests are waiting.");
        WhitelistStore.Request r = open.get(0);
        return new CrossContext.Reply(open.size() + " waiting. Oldest: **" + BridgeFormat.escapeMarkdown(r.name()) + "**, asked <t:" + r.requestedAt()
                + ":R>.\nUUID `" + r.uuid() + "`", null, List.of(
                Button.success(Interactions.id(KEY, "wl", "yes", r.uuid()), "Approve"),
                Button.danger(Interactions.id(KEY, "wl", "no", r.uuid()), "Deny")));
    }

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        Guild guild = event.getGuild();
        if (guild == null || args.length < 2) return;
        Member member = event.getMember();
        User user = event.getUser();
        Boolean want = args[0].equals("maint") ? maintenance.take(user.getId(), args[1]) : null;
        event.editComponents(List.of()).queue(ok -> { }, err -> { });
        ctx.run(() -> {
            String text;
            try {
                text = args[0].equals("maint") ? switchMaintenance(guild, member, user, want) : decideWhitelist(guild, member, user, args);
            } catch (RuntimeException e) {
                ctx.warn.accept("/remote button failed: " + e);
                text = "The Minecraft server didn't answer in time. Check whether it happened before you try again.";
            }
            Interactions.reply(event, text);
        });
    }

    private String switchMaintenance(Guild guild, Member member, User user, Boolean want) {
        if (want == null) return "That was already used or is too old. Nothing happened; start again.";
        String denied = denied(member, user, "maintenance", Tier.ADMIN);
        if (denied != null) return denied;
        if (!ctx.running("staff")) return "The staff tools module is off in Minecraft.";
        String actor = ctx.actorName(user);
        int kicked = ctx.bridge.callSyncBlocking(() -> ctx.game.staff().setMaintenance(want, actor)); // writes the Minecraft audit
        ctx.discordAudit.record(guild.getId(), user.getId(), want ? "remote.maintenance-on" : "remote.maintenance-off", "", kicked + " disconnected");
        return want ? "Maintenance is on. " + kicked + " player" + (kicked == 1 ? " was" : "s were") + " disconnected." : "Maintenance is off. Everyone can join again.";
    }

    private String decideWhitelist(Guild guild, Member member, User user, String[] args) {
        String denied = denied(member, user, "whitelist", Tier.ADMIN);
        if (denied != null) return denied;
        if (args.length < 3) return "That button is broken. Run `/remote whitelist` again.";
        boolean approve = args[1].equals("yes");
        UUID uuid = UUID.fromString(args[2]);
        WhitelistStore.Request r = ctx.game.whitelist().decide(uuid, approve, ctx.actorName(user), CrossContext.now());
        if (r == null) return "That request was already decided.";
        if (approve) {
            ctx.bridge.callSyncBlocking(() -> {
                Bukkit.getOfflinePlayer(uuid).setWhitelisted(true);
                return true;
            });
        }
        ctx.audit(guild, user, approve ? "whitelist-approve" : "whitelist-deny", r.name(), "from Discord");
        return "**" + BridgeFormat.escapeMarkdown(r.name()) + "** " + (approve ? "is now whitelisted." : "was denied.") + " Run `/remote whitelist` for the next one.";
    }

    // ---- player actions ------------------------------------------------------------------------------------------------

    /** Main-thread facts about the target, and the result of the parts that must run there. */
    private record Facts(boolean online, boolean exempt, int targetLevel, int actorLevel) { }

    private CrossContext.Reply player(SlashCommandInteractionEvent event, Guild guild, Member member) {
        Action action = Action.valueOf(event.getOption("action", OptionMapping::getAsString));
        String denied = denied(member, event.getUser(), "players", action.tier);
        if (denied != null) return CrossContext.Reply.of(denied);
        if (action != Action.MESSAGE && !ctx.running("moderation")) return CrossContext.Reply.of("The moderation module is off in Minecraft.");
        CrossContext.Person target = ctx.person(event);
        if (target == null) return CrossContext.Reply.of("Give the name of a player who has joined before, or pick a linked member.");
        ModService.Who actor = ctx.actor(event.getUser());
        if (target.uuid().equals(actor.uuid()) && action != Action.MESSAGE) return CrossContext.Reply.of("You can't do that to yourself.");
        Facts f = ctx.bridge.callSyncBlocking(() -> {
            Player p = Bukkit.getPlayer(target.uuid());
            Player a = actor.uuid() == null ? null : Bukkit.getPlayer(actor.uuid());
            return new Facts(p != null, p != null && p.hasPermission(ModCommands.EXEMPT_PERMISSION),
                    p == null ? 0 : StaffRules.level(p::hasPermission), a == null ? -1 : StaffRules.level(a::hasPermission));
        });
        String name = "**" + BridgeFormat.escapeMarkdown(target.name()) + "**";
        if (action.needsOnline() && !f.online()) return CrossContext.Reply.of(name + " isn't online.");
        String refused = refusal(action, f.exempt(), f.targetLevel(), f.actorLevel());
        if (refused != null) return CrossContext.Reply.of(name + " " + refused);
        String raw = event.getOption("reason", OptionMapping::getAsString);
        if (action == Action.MESSAGE) {
            String text = ChatBridge.sanitizeForMinecraft(raw == null ? "" : raw, 200);
            if (text.isBlank()) return CrossContext.Reply.of("Write the message in `reason`.");
            onMain(target.uuid(), p -> p.sendMessage("\u00a7c[Staff] \u00a7e" + actor.name() + "\u00a77: \u00a7f" + text));
            ctx.audit(guild, event.getUser(), "remote.message", target.name(), text);
            return CrossContext.Reply.of("Sent to " + name + ".");
        }
        PunishRules.Reason reason = PunishRules.cleanReason(raw == null ? "" : raw);
        if (!reason.ok()) return CrossContext.Reply.of(reason.error());
        ModService.Who who = ModService.Who.player(target.uuid(), target.name());
        long now = CrossContext.now();
        String detail = reason.text();
        String done;
        switch (action) {
            case KICK -> {
                boolean kicked = Boolean.TRUE.equals(ctx.bridge.callSyncBlocking(() -> {
                    Player p = Bukkit.getPlayer(target.uuid());
                    if (p == null) return false;
                    p.kickPlayer("You were kicked: " + reason.text());
                    return true;
                }));
                if (!kicked) return CrossContext.Reply.of(name + " just left.");
                ctx.game.sanctions().add(target.uuid(), target.name(), actor.uuid(), actor.name(), Sanction.KICK, reason.text(), now, null);
                done = "Kicked " + name + ".";
            }
            case MUTE -> {
                PunishRules.Length length = PunishRules.parseLength(event.getOption("length", "1h", OptionMapping::getAsString));
                if (!length.ok()) return CrossContext.Reply.of(length.error());
                ModService.Issue issue = ctx.game.mod().mute(who, actor, f.exempt(), length.seconds(), reason.text());
                if (!issue.ok()) return CrossContext.Reply.of(name + " can't be muted.");
                String notice = ModView.muteNotice(issue.punishment(), now);
                onMain(target.uuid(), p -> Msg.err(p, notice));
                detail = event.getOption("length", "1h", OptionMapping::getAsString) + ": " + reason.text();
                done = "Muted " + name + " (case P" + issue.punishment().id() + ").";
            }
            case UNMUTE -> {
                if (ctx.game.mod().unmute(target.uuid(), actor.name()).isEmpty()) return CrossContext.Reply.of(name + " isn't muted.");
                onMain(target.uuid(), p -> Msg.ok(p, "You can chat again."));
                done = name + " can chat again.";
            }
            case WARN -> {
                ModService.Issue issue = ctx.game.mod().warn(who, actor, f.exempt(), reason.text());
                if (!issue.ok()) return CrossContext.Reply.of(name + " can't be warned.");
                String notice = ModView.warnNotice(issue.punishment(), issue.activeWarnings());
                onMain(target.uuid(), p -> Msg.err(p, notice));
                done = "Warned " + name + "; they have " + issue.activeWarnings() + " active warning" + (issue.activeWarnings() == 1 ? "" : "s") + ".";
            }
            case FREEZE -> {
                ModService.Freeze freeze = ctx.game.mod().freeze(who, actor, f.exempt());
                if (!freeze.ok()) return CrossContext.Reply.of(name + " can't be frozen.");
                if (!freeze.changed()) return CrossContext.Reply.of(name + " is already frozen.");
                onMain(target.uuid(), p -> Msg.err(p, ModView.freezeNotice(actor.name())));
                done = "Froze " + name + ".";
            }
            default -> {
                if (!ctx.game.mod().unfreeze(target.uuid())) return CrossContext.Reply.of(name + " isn't frozen.");
                onMain(target.uuid(), p -> Msg.ok(p, ModView.unfreezeNotice()));
                done = "Released " + name + ".";
            }
        }
        ctx.audit(guild, event.getUser(), "remote." + action.name().toLowerCase(Locale.ROOT), target.name(), detail);
        return CrossContext.Reply.of(done);
    }

    /**
     * Pure hierarchy rule. {@code actorLevel} is -1 when the staff member is not online in Minecraft: then their tier
     * alone counts, but they still can't touch someone who holds a staff level.
     */
    static String refusal(Action action, boolean exempt, int targetLevel, int actorLevel) {
        if (!action.punishes()) return null;
        if (exempt) return "can't be punished (exempt).";
        if (targetLevel > 0 && actorLevel <= targetLevel) return "has the same or a higher staff level than you. Join the Minecraft server if yours is higher.";
        return null;
    }

    private void onMain(UUID uuid, java.util.function.Consumer<Player> work) {
        Tasks.sync(ctx.plugin, () -> {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) work.accept(p);
        });
    }
}
