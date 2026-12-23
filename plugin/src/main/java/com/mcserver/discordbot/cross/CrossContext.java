package com.mcserver.discordbot.cross;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import com.mcserver.discordbot.admin.AdminGuard;
import com.mcserver.discordbot.admin.ServerBridge;
import com.mcserver.discordbot.admin.Tier;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameplayModule;
import com.mcserver.discordbot.game.mod.ModService;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.DiscordTasks;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.linking.LinkEffects;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.settings.ModuleManager;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * What every cross-platform module shares: who a person is on the other side, who may do what, where an action is
 * audited, and how a Discord command waits for Minecraft without holding up Discord.
 */
public final class CrossContext {

    /** A private answer to a command or button. */
    public record Reply(String text, MessageEmbed embed, List<Button> buttons) {
        public static Reply of(String text) { return new Reply(text, null, List.of()); }

        public static Reply of(MessageEmbed embed) { return new Reply(null, embed, List.of()); }
    }

    /** A Minecraft player, and their Discord account when linked. */
    public record Person(UUID uuid, String name, String discordId) { }

    /** {@code known} is false when Discord could not be asked; a known null member is not in the server. */
    public record Lookup(boolean known, Member member) { }

    public final JavaPlugin plugin;
    public final Database db;
    public final GameplayModule.Services game;
    public final LinkStore links;
    public final LinkEffects effects;
    public final AdminGuard guard;
    public final ServerBridge bridge;
    public final ModuleManager manager;
    public final GuildModules modules;
    public final GuildConfig config;
    public final DiscordAudit discordAudit;
    public final DiscordTasks tasks;
    public final Supplier<JDA> jda;
    public final Consumer<String> warn;
    private final ExecutorService pool = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "Minecord-Cross");
        t.setDaemon(true);
        return t;
    });

    public CrossContext(JavaPlugin plugin, Database db, GameplayModule.Services game, LinkStore links, LinkEffects effects,
                        AdminGuard guard, ServerBridge bridge, ModuleManager manager, GuildModules modules, GuildConfig config,
                        DiscordAudit discordAudit, DiscordTasks tasks, Supplier<JDA> jda, Consumer<String> warn) {
        this.plugin = plugin;
        this.db = db;
        this.game = game;
        this.links = links;
        this.effects = effects;
        this.guard = guard;
        this.bridge = bridge;
        this.manager = manager;
        this.modules = modules;
        this.config = config;
        this.discordAudit = discordAudit;
        this.tasks = tasks;
        this.jda = jda;
        this.warn = warn;
    }

    public void shutdown() {
        pool.shutdownNow();
    }

    public static long now() {
        return System.currentTimeMillis() / 1000;
    }

    /** The connected bot, or null while Discord is unavailable. */
    public JDA connected() {
        JDA current = jda.get();
        return current != null && current.getStatus() == JDA.Status.CONNECTED ? current : null;
    }

    public boolean running(String moduleId) {
        return manager.isRunning(moduleId);
    }

    public boolean setting(String key) {
        return game.settings().getBoolean(key);
    }

    // ---- answering ---------------------------------------------------------------------------------------------------

    /**
     * Acknowledges privately, does the work on a worker thread and answers. The work may wait for the Minecraft main
     * thread or for Discord. It must check permissions itself before changing anything.
     */
    public void answer(IReplyCallback event, Supplier<Reply> work) {
        event.deferReply(true).queue(ok -> { }, err -> { });
        run(() -> {
            Reply reply;
            try {
                reply = work.get();
            } catch (ServerBridge.ServerCallException e) {
                reply = Reply.of("The Minecraft server didn't answer in time. Check whether it happened before you try again.");
            } catch (RuntimeException e) {
                warn.accept("A cross-platform command failed: " + e);
                reply = Reply.of("Something went wrong. Check the result before you try again.");
            }
            send(event, reply);
        });
    }

    public void run(Runnable work) {
        try {
            pool.execute(work);
        } catch (RejectedExecutionException ignored) {
            // Shutting down.
        }
    }

    private static void send(IReplyCallback event, Reply reply) {
        if (reply == null) return;
        String text = reply.text() == null ? null : clip(reply.text(), 1950);
        var action = reply.embed() != null ? event.getHook().sendMessageEmbeds(reply.embed()) : event.getHook().sendMessage(text);
        if (reply.embed() != null && text != null) action = action.setContent(text);
        if (!reply.buttons().isEmpty()) action = action.addComponents(ActionRow.of(reply.buttons()));
        action.setEphemeral(true).queue(ok -> { }, err -> { });
    }

    public static String clip(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }

    // ---- people ------------------------------------------------------------------------------------------------------

    /** The player meant by the {@code user} or {@code player} option, or null when there is none or nobody is known. */
    public Person person(SlashCommandInteractionEvent event) {
        User user = event.getOption("user", OptionMapping::getAsUser);
        if (user != null) return byDiscord(user.getId());
        String name = event.getOption("player", OptionMapping::getAsString);
        return name == null ? null : byName(name.trim());
    }

    /** The linked player of a Discord account, or null when it is not linked. */
    public Person byDiscord(String discordId) {
        UUID uuid = links.getUuidByDiscordId(discordId);
        return uuid == null ? null : new Person(uuid, nameOf(uuid), discordId);
    }

    public Person byName(String name) {
        UUID uuid = links.getUuidByUsername(name);
        return uuid == null ? null : new Person(uuid, nameOf(uuid), links.getDiscordId(uuid));
    }

    private String nameOf(UUID uuid) {
        String name = links.getUsername(uuid);
        return name == null ? uuid.toString() : name;
    }

    /** Asks Discord when the member is not cached. Blocking: never call it from a Discord callback or the main thread. */
    public static Lookup member(Guild guild, String discordId) {
        Member cached = guild.getMemberById(discordId);
        if (cached != null) return new Lookup(true, cached);
        try {
            return new Lookup(true, guild.retrieveMemberById(discordId).complete());
        } catch (ErrorResponseException e) {
            boolean gone = e.getErrorResponse() == ErrorResponse.UNKNOWN_MEMBER || e.getErrorResponse() == ErrorResponse.UNKNOWN_USER;
            return new Lookup(gone, null);
        } catch (RuntimeException e) {
            return new Lookup(false, null);
        }
    }

    // ---- staff -------------------------------------------------------------------------------------------------------

    /** The Minecraft staff tier of a Discord member (config.yml {@code server-admin}); checked when the action runs. */
    public Tier tier(Member member) {
        return member == null ? Tier.NONE : guard.tierOf(member, member.getId());
    }

    public static String needs(Tier tier) {
        return "You need the **" + tier.label() + "** server tier for that (`server-admin` in config.yml).";
    }

    /** The name written in Minecraft records: the linked player, or {@code discord:<name>}. */
    public String actorName(User user) {
        Person p = byDiscord(user.getId());
        return p != null ? p.name() : clip("discord:" + user.getName(), 40);
    }

    public ModService.Who actor(User user) {
        Person p = byDiscord(user.getId());
        return p != null ? ModService.Who.player(p.uuid(), p.name()) : new ModService.Who(null, actorName(user));
    }

    /** Writes the action to both audit trails: the Discord one and the Minecraft one. */
    public void audit(Guild guild, User actor, String action, String target, String detail) {
        discordAudit.record(guild.getId(), actor.getId(), action, target, detail);
        game.audit().record(actorName(actor), action, target, detail);
    }

    /** {@link #audit} for something a sync did by itself. */
    public void auditSync(Guild guild, String action, String target, String detail) {
        discordAudit.record(guild.getId(), guild.getSelfMember().getId(), action, target, detail);
        game.audit().record("minecord-sync", action, target, detail);
    }

    /** Null, or why an interaction must stop: outside a server, or the module is off there. */
    public Guild guildOf(IReplyCallback event, String moduleId) {
        Guild guild = event.getGuild();
        if (guild == null) {
            Interactions.reply(event, "Use this in a server.");
            return null;
        }
        if (!modules.isOn(guild.getId(), moduleId)) {
            Interactions.reply(event, "That feature is switched off in this server.");
            return null;
        }
        return guild;
    }
}
