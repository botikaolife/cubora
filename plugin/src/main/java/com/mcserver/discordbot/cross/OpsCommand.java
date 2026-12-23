package com.mcserver.discordbot.cross;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.doctor.Checkup;
import com.mcserver.discordbot.game.doctor.Doctor;
import com.mcserver.discordbot.game.ops.BackupFiles;
import com.mcserver.discordbot.game.ops.HealthModule;
import com.mcserver.discordbot.game.ops.OpsAlerts;
import com.mcserver.discordbot.game.ops.OpsStore;
import com.mcserver.discordbot.game.ops.OpsWiring;
import com.mcserver.discordbot.game.ops.SecurityModule;
import com.mcserver.discordbot.game.ops.SecurityStore;
import com.mcserver.discordbot.game.ops.Trend;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.guild.Interactions;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.components.buttons.Button;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * {@code /ops}: how the Minecraft server is doing, its backups and what staff should look at, and the alerts in a staff
 * channel. A backup can be made from here but not put back: that stays in Minecraft and the console.
 */
public final class OpsCommand implements CrossCommand, SlashCapable, Interactions.Handler {

    static final String KEY = "ops";
    private static final String CHANNEL = "opscast.alerts";
    /** A crash is told right after the start, when the bot is still connecting. */
    private static final int CONNECT_TRIES = 12;
    private static final long CONNECT_WAIT = 5;

    private final CrossContext ctx;

    OpsCommand(CrossContext ctx) {
        this.ctx = ctx;
    }

    private OpsWiring ops() {
        return ctx.game.ops();
    }

    // ---- alerts

    /** From any thread. Quiet in servers where no channel was chosen: staff in the game were told too. */
    void post(OpsStore.Signal s) {
        ctx.run(() -> post(s, 0));
    }

    private void post(OpsStore.Signal s, int tries) {
        if (!ctx.running(CrossModules.OPSCAST)) return;
        JDA jda = ctx.connected();
        if (jda == null) {
            if (tries < CONNECT_TRIES) ctx.tasks.later(CONNECT_WAIT, () -> post(s, tries + 1));
            return;
        }
        for (Guild guild : jda.getGuilds()) {
            if (!ctx.modules.isOn(guild.getId(), CrossModules.OPSCAST)) continue;
            TextChannel channel = ctx.config.channel(guild, CHANNEL);
            // Checked every time: someone may have opened the channel for everyone since.
            if (channel == null || problem(channel) != null) continue;
            try {
                var message = channel.sendMessage((s.status().equals("OPEN") ? "🔎 **" : "⚠️ **") + OpsAlerts.Kind.label(s.kind()) + "** " + CrossContext.clip(plain(s.text()), 1800))
                        .setAllowedMentions(List.<Message.MentionType>of());
                if (s.status().equals("OPEN")) {
                    message = message.addComponents(ActionRow.of(Button.success(Interactions.id(KEY, "handled", s.id()), "Handled"), Button.secondary(Interactions.id(KEY, "dismiss", s.id()), "It was nothing")));
                }
                message.queue(ok -> { }, err -> { });
            } catch (RuntimeException e) {
                ctx.warn.accept("An alert could not be posted on Discord: " + e.getMessage());
            }
        }
    }

    private static String problem(TextChannel channel) {
        if (channel == null) return "that text channel doesn't exist";
        if (!channel.canTalk()) return "I can't write there";
        return channel.getGuild().getPublicRole().hasPermission(channel, Permission.VIEW_CHANNEL) ? "everyone can read it and alerts are for staff" : null;
    }

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        Guild guild = event.getGuild();
        if (guild == null || args.length != 2 || !args[1].matches("\\d{1,15}")) return;
        if (!ctx.tier(event.getMember()).atLeast(Tier.ADMIN)) {
            Interactions.reply(event, CrossContext.needs(Tier.ADMIN));
            return;
        }
        long id = Long.parseLong(args[1]);
        String by = ctx.actorName(event.getUser());
        ctx.answer(event, () -> {
            if (!ctx.running("security")) return CrossContext.Reply.of(off("security"));
            String said = ops().security.decide(id, args[0].equals("handled"), by, "");
            ctx.discordAudit.record(guild.getId(), event.getUser().getId(), "signal." + args[0], "#" + id, "");
            // Whoever comes next sees at once that it is taken care of.
            event.getMessage().editMessage(event.getMessage().getContentRaw() + "\n-# " + plain(said + " (" + by + ")")).setComponents().setAllowedMentions(List.<Message.MentionType>of())
                    .queue(ok -> { }, err -> { });
            return CrossContext.Reply.of(plain(said));
        });
    }

    // ---- /ops

    @Override public String getName() { return "ops"; }
    @Override public String getDescription() { return "Server health, backups and warnings of the Minecraft server (staff)"; }
    @Override public String getUsage() { return "/ops <health|trend|backups|backup|signals|access|actions|check|setup|off>"; }
    @Override public String getExample() { return "/ops health"; }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("ops", getDescription()).addSubcommands(
                new SubcommandData("health", "How the Minecraft server is doing right now"),
                new SubcommandData("trend", "Speed, memory and players over time").addOptions(
                        new OptionData(OptionType.INTEGER, "hours", "How far back (24 when left out)", false).setRequiredRange(1, 720)),
                new SubcommandData("backups", "Show the backups"),
                new SubcommandData("backup", "Make a backup now").addOptions(
                        new OptionData(OptionType.BOOLEAN, "worlds", "Also the worlds. The server may stutter for a moment", false)),
                new SubcommandData("signals", "What someone should look at"),
                new SubcommandData("access", "Who has staff access in Minecraft"),
                new SubcommandData("actions", "Sensitive staff actions nobody looked at yet"),
                new SubcommandData("check", "What still needs fixing on the server"),
                new SubcommandData("setup", "Choose the staff channel for alerts").addOptions(
                        new OptionData(OptionType.CHANNEL, "channel", "A channel only staff can read", true).setChannelTypes(ChannelType.TEXT)),
                new SubcommandData("off", "Stop posting alerts"));
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = ctx.guildOf(event, CrossModules.OPSCAST);
        if (guild == null) return;
        String sub = event.getSubcommandName() == null ? "health" : event.getSubcommandName();
        Tier needed = sub.equals("health") || sub.equals("trend") ? Tier.HELPER : Tier.ADMIN;
        if (!ctx.tier(event.getMember()).atLeast(needed)) {
            Interactions.reply(event, CrossContext.needs(needed));
            return;
        }
        switch (sub) {
            case "trend" -> {
                int hours = event.getOption("hours", 24, OptionMapping::getAsInt);
                answer(event, "health", () -> trend(hours));
            }
            case "backups" -> answer(event, "backups", this::backups);
            case "backup" -> backup(event, guild, event.getOption("worlds", false, OptionMapping::getAsBoolean));
            case "signals" -> answer(event, "security", this::signals);
            case "access" -> answer(event, "security", this::access);
            case "actions" -> answer(event, "security", this::actions);
            case "check" -> ctx.answer(event, () -> CrossContext.Reply.of(check()));
            case "setup", "off" -> channel(event, guild, sub.equals("setup"));
            default -> answer(event, "health", this::health);
        }
    }

    private void answer(SlashCommandInteractionEvent event, String module, Supplier<String> work) {
        ctx.answer(event, () -> CrossContext.Reply.of(ctx.running(module) ? work.get() : off(module)));
    }

    private static String off(String module) {
        return "That is switched off on the Minecraft server. Turn it on there: `/settings set " + module + ".enabled on`.";
    }

    private static String plain(String text) {
        return BridgeFormat.escapeMarkdown(BridgeFormat.stripLegacyCodes(text));
    }

    private String health() {
        HealthModule.Now n = ctx.bridge.callSyncBlocking(() -> ops().health.read());
        return (n.tps()[0] >= 18 ? "🟢" : n.tps()[0] >= 15 ? "🟡" : "🔴") + " **" + Trend.number(Math.min(20, n.tps()[0])) + " TPS** (5 min " + Trend.number(Math.min(20, n.tps()[1])) + ", 15 min "
                + Trend.number(Math.min(20, n.tps()[2])) + "), " + Trend.number(n.mspt()) + " ms per tick\nMemory: " + n.usedMb() + " of " + n.maxMb() + " MB\nDisk: " + n.freeGb() + " GB free\nUp for "
                + Durations.format(n.upSeconds()) + "\nPlayers: " + n.players() + " of " + n.maxPlayers();
    }

    private String trend(int hours) {
        long now = CrossContext.now();
        List<OpsStore.Point> points = ops().store.points(now - hours * 3600L);
        if (points.isEmpty()) return "Nothing was recorded in that time yet.";
        StringBuilder sb = new StringBuilder("Average TPS, slowest TPS, most memory, most players:\n");
        for (Trend.Slot s : Trend.slots(points, now - hours * 3600L, now, 12)) {
            sb.append("<t:").append(s.from()).append(hours > 24 ? ":f> " : ":t> ");
            if (s.points() == 0) sb.append("not running\n");
            else sb.append('`').append(Trend.bar(s.tps(), 20)).append("` ").append(Trend.number(s.tps())).append(", ").append(Trend.number(s.lowestTps())).append(", ").append(s.memory()).append("%, ").append(s.players()).append('\n');
        }
        return sb.toString();
    }

    private String backups() {
        List<BackupFiles.Info> all = ops().backups.known();
        if (all.isEmpty()) return "There are no backups yet. `/ops backup` makes one.";
        StringBuilder sb = new StringBuilder();
        for (BackupFiles.Info i : all.subList(0, Math.min(15, all.size()))) {
            sb.append("**").append(plain(i.id())).append("** <t:").append(i.at()).append(":R>, ").append(Math.max(1, i.bytes() / (1024 * 1024))).append(" MB").append(i.worlds() ? ", with worlds" : "").append('\n');
        }
        return sb.append("Putting one back is done in Minecraft or the console: `/backup restore`.").toString();
    }

    /** The same list as {@code /minecord check}, without what is fine. */
    private String check() {
        CompletableFuture<List<Checkup.Finding>> found = new CompletableFuture<>();
        ctx.bridge.callSyncBlocking(() -> {
            ctx.game.doctor().check(found::complete);
            return null;
        });
        List<Checkup.Finding> all;
        try {
            all = found.get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            all = null;
        } catch (ExecutionException | TimeoutException e) {
            all = null;
        }
        if (all == null) return "The check gave no answer. Try `/minecord check` in the console.";
        StringBuilder sb = new StringBuilder("**").append(Doctor.summary(all)).append("**\n");
        for (Checkup.Finding f : all) {
            if (f.level() != Checkup.Level.GOOD) sb.append(f.level() == Checkup.Level.FIX ? "🔴 " : "🟡 ").append(plain(f.text())).append(' ').append(plain(f.fix())).append('\n');
        }
        return CrossContext.clip(sb.toString(), 1900);
    }

    private void backup(SlashCommandInteractionEvent event, Guild guild, boolean worlds) {
        String by = ctx.actorName(event.getUser());
        answer(event, "backups", () -> ctx.bridge.callSyncBlocking(() -> {
            String[] said = {"Making a backup" + (worlds ? " with the worlds" : "") + ". `/ops backups` shows it when it is ready."};
            boolean[] answered = new boolean[1];
            ops().backups.make(BackupFiles.MANUAL, by, "from Discord", worlds, text -> {
                if (!answered[0]) said[0] = text; // refused right away
            });
            answered[0] = true;
            ctx.audit(guild, event.getUser(), "backup.request", "", worlds ? "with worlds" : "");
            return said[0];
        }));
    }

    private String signals() {
        SecurityModule.Overview o = ops().security.overview();
        StringBuilder sb = new StringBuilder("Waiting: **" + o.signals() + "** signals, **" + o.actions() + "** staff actions, access of **" + o.access() + "** staff, **" + o.reports() + "** reports, **"
                + o.appeals() + "** appeals.\n");
        for (OpsStore.Signal s : ops().store.open(10)) {
            sb.append("**#").append(s.id()).append(' ').append(OpsAlerts.Kind.label(s.kind())).append("** <t:").append(s.at()).append(":R> ").append(plain(s.text())).append('\n');
        }
        return sb.append("In Minecraft: `/security handled <number>` or `/security dismiss <number>`.").toString();
    }

    private String access() {
        long now = CrossContext.now();
        StringBuilder sb = new StringBuilder();
        for (SecurityStore.Access a : ops().security.staff()) {
            String due = ops().security.due(a, now);
            sb.append(due == null ? "🟢 **" : "🟡 **").append(plain(a.name())).append("** ").append(plain(CrossContext.clip(a.powers(), 120))).append(due == null ? "" : " (" + due + ")").append('\n');
        }
        return sb.isEmpty() ? "Nobody with staff access was seen yet." : sb.append("In Minecraft: `/security access <player> ok` when it is right.").toString();
    }

    private String actions() {
        List<AuditLog.Entry> all = ops().security.waiting();
        if (all.isEmpty()) return "Every sensitive action was looked at.";
        StringBuilder sb = new StringBuilder();
        for (AuditLog.Entry e : all.subList(0, Math.min(15, all.size()))) {
            sb.append("**#").append(e.id()).append("** <t:").append(e.createdAt()).append(":R> ").append(plain(e.actor())).append(' ').append(plain(e.action())).append(' ').append(plain(e.target())).append('\n');
        }
        return sb.append(all.size() > 15 ? all.size() - 15 + " more. " : "").append("In Minecraft: `/security ok <number>` ticks one off.").toString();
    }

    private void channel(SlashCommandInteractionEvent event, Guild guild, boolean on) {
        if (!on) {
            ctx.config.set(guild.getId(), CHANNEL, "");
            ctx.audit(guild, event.getUser(), "opscast.off", "", "");
            Interactions.reply(event, "Alerts are no longer sent here.");
            return;
        }
        TextChannel channel = event.getOption("channel", OptionMapping::getAsChannel) instanceof TextChannel t ? t : null;
        String problem = problem(channel);
        if (problem != null) {
            Interactions.reply(event, "Can't post there: " + problem + ".");
            return;
        }
        ctx.config.set(guild.getId(), CHANNEL, channel.getId());
        ctx.audit(guild, event.getUser(), "opscast.setup", "#" + channel.getName(), "");
        Interactions.reply(event, "Alerts about lag, crashes, backups and security go to " + channel.getAsMention() + ". What sets one off is in Minecraft: `/settings`.");
    }
}
