package com.mcserver.discordbot.listeners;

import com.mcserver.discordbot.automod.AutoModListener;
import com.mcserver.discordbot.bridge.BridgeEvent;
import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.bridge.BridgeInbound;
import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.MessageContext;
import com.mcserver.discordbot.linking.LinkStore;
import com.mcserver.discordbot.util.AfkManager;
import com.mcserver.discordbot.util.LevelingStore;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.message.MessageUpdateEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.LongSupplier;

public class MessageListener extends ListenerAdapter {

    private final Map<String, BotCommand> commands;
    private final String prefix;
    private final boolean prefixCommands;
    private final Predicate<String> leveling;
    private final AfkManager afkManager;
    private final LevelingStore levelingStore;
    private final ChatBridge chatBridge;
    private final LinkStore linkStore;
    private final LongSupplier xpPerMessage;
    private final LongSupplier xpCooldownSeconds;
    private final AutoModListener autoMod;
    private final Predicate<String> autoModOn;
    /** False for a command whose module is switched off in that server (see GuildModules). */
    private volatile BiPredicate<String, String> commandAllowed = (guildId, command) -> true;

    public MessageListener(Map<String, BotCommand> commands, String prefix, boolean prefixCommands, Predicate<String> leveling,
                            AfkManager afkManager, LevelingStore levelingStore, ChatBridge chatBridge, LinkStore linkStore,
                            LongSupplier xpPerMessage, LongSupplier xpCooldownSeconds, AutoModListener autoMod,
                            Predicate<String> autoModOn) {
        this.commands = commands;
        this.prefix = prefix;
        this.prefixCommands = prefixCommands;
        this.leveling = leveling;
        this.afkManager = afkManager;
        this.levelingStore = levelingStore;
        this.chatBridge = chatBridge;
        this.linkStore = linkStore;
        this.xpPerMessage = xpPerMessage;
        this.xpCooldownSeconds = xpCooldownSeconds;
        this.autoMod = autoMod;
        this.autoModOn = autoModOn;
    }

    public void setCommandGate(BiPredicate<String, String> gate) {
        this.commandAllowed = gate == null ? (guildId, command) -> true : gate;
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (event.getAuthor().isBot() || !event.isFromGuild()) return;

        // AutoMod first: a message it removes is never relayed to Minecraft, counted for XP or run as a command.
        if (autoModOn.test(event.getGuild().getId()) && autoMod.check(event)) return;

        handleAfk(event);

        String content = event.getMessage().getContentRaw();

        if (prefixCommands && content.startsWith(prefix)) {
            handleCommand(event, content);
            return;
        }

        // Not a command. Relaying comes first, so nothing else delays the line in Minecraft.
        if (chatBridge.relays(BridgeEvent.FROM_DISCORD) && chatBridge.isBridgeChannel(event.getChannel().getId())) {
            relayToMinecraft(event);
        }
        if (leveling.test(event.getGuild().getId())) awardXp(event);
    }

    private void relayToMinecraft(MessageReceivedEvent event) {
        Message message = event.getMessage();
        // Pins, boosts, new threads and the like are not something a person said.
        if (message.getType().isSystem()) return;
        // getContentDisplay() renders mentions as names instead of raw <@id> tags.
        List<BridgeInbound.File> files = message.getAttachments().stream()
                .map(a -> new BridgeInbound.File(a.getUrl(), a.isImage(), a.isVideo())).toList();
        List<BridgeInbound.Part> line = BridgeInbound.parts(message.getContentDisplay(), files, message.getStickers().size(), 256);
        if (line.isEmpty()) return;
        if (!chatBridge.allowFromDiscord(event.getAuthor().getId())) {
            // Tells the author this one did not arrive. Fails quietly without the Add Reactions permission.
            try {
                message.addReaction(Emoji.fromUnicode("\u23F3")).queue(s -> {}, e -> {});
            } catch (RuntimeException ignored) {
                // Missing permission: nothing else to do.
            }
            return;
        }
        // Linked users show up with their Minecraft name; everyone else keeps their Discord display name.
        String minecraftName = linkStore.getMinecraftNameByDiscordId(event.getAuthor().getId());
        String displayName = minecraftName != null ? minecraftName
                : event.getMember() != null ? event.getMember().getEffectiveName() : event.getAuthor().getName();
        chatBridge.sendToMinecraft(BridgeInbound.sanitize(displayName, 32), line);
        StringBuilder words = new StringBuilder(message.getContentDisplay());
        for (BridgeInbound.File file : files) words.append(' ').append(file.url());
        chatBridge.relayAcross(event.getChannel().getId(), displayName, event.getAuthor().getEffectiveAvatarUrl(),
                event.getGuild().getName(), words.toString().strip());
    }

    @Override
    public void onMessageUpdate(MessageUpdateEvent event) {
        // Only AutoMod looks at edits: an edited command is not run again, and earns no XP.
        if (event.getAuthor().isBot() || !event.isFromGuild()) return;
        if (autoModOn.test(event.getGuild().getId())) autoMod.checkEdit(event);
    }

    private void handleCommand(MessageReceivedEvent event, String content) {
        String[] parts = content.substring(prefix.length()).trim().split("\\s+");
        if (parts.length == 0 || parts[0].isEmpty()) return;

        BotCommand command = commands.get(parts[0].toLowerCase());
        if (command == null || !commandAllowed.test(event.getGuild().getId(), command.getName())) return;

        String[] args = new String[parts.length - 1];
        System.arraycopy(parts, 1, args, 0, args.length);

        try {
            command.execute(new MessageContext(event), args);
        } catch (Exception e) {
            event.getChannel().sendMessage("Something went wrong running that command.").queue();
            e.printStackTrace();
        }
    }

    private void awardXp(MessageReceivedEvent event) {
        LevelingStore.LevelUpResult result = levelingStore.addXpIfOffCooldown(
                event.getGuild().getId(), event.getAuthor().getId(), xpPerMessage.getAsLong(), xpCooldownSeconds.getAsLong());
        if (result == null || result.newLevel() <= result.oldLevel()) return;

        String minecraftName = linkStore.getMinecraftNameByDiscordId(event.getAuthor().getId());
        String who = event.getAuthor().getAsMention()
                + (minecraftName != null ? " (**" + BridgeFormat.escapeMarkdown(minecraftName) + "**)" : "");
        event.getChannel().sendMessage(
                "🎉 " + who + " leveled up to **Level " + result.newLevel() + "**!"
        ).queue();
    }

    private void handleAfk(MessageReceivedEvent event) {
        String guildId = event.getGuild().getId();
        String authorId = event.getAuthor().getId();

        // Welcome back: clear AFK if the person who was AFK talks again.
        AfkManager.AfkEntry own = afkManager.removeAfk(guildId, authorId);
        if (own != null) {
            event.getChannel().sendMessage("Welcome back " + event.getAuthor().getAsMention() + ", I've cleared your AFK status.")
                    .queue(sent -> sent.delete().queueAfter(8, java.util.concurrent.TimeUnit.SECONDS), error -> { });
        }

        // Let the author know if they pinged someone who's AFK.
        List<Member> mentioned = event.getMessage().getMentions().getMembers();
        if (mentioned.isEmpty()) return;

        StringBuilder notice = new StringBuilder();
        for (Member member : mentioned) {
            if (member.getId().equals(authorId)) continue;
            AfkManager.AfkEntry entry = afkManager.getAfk(guildId, member.getId());
            if (entry == null) continue;
            String elapsed = formatSince(entry.since());
            notice.append(member.getAsMention()).append(" is AFK: ").append(entry.reason())
                    .append(" (").append(elapsed).append(" ago)\n");
        }
        if (notice.length() > 0) {
            event.getChannel().sendMessage(notice.toString()).queue();
        }
    }

    private String formatSince(Instant since) {
        Duration d = Duration.between(since, Instant.now());
        if (d.toMinutes() < 1) return "just now";
        if (d.toHours() < 1) return d.toMinutes() + "m";
        if (d.toDays() < 1) return d.toHours() + "h";
        return d.toDays() + "d";
    }
}
