package com.mcserver.discordbot.guild.voice;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.commands.SlashCapable;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.guild.DiscordAudit;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.guild.Interactions;
import com.mcserver.discordbot.guild.Staff;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.channel.middleman.AudioChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;

import java.util.EnumSet;
import java.util.List;
import java.util.function.Supplier;

/**
 * Temporary voice rooms. Joining the lobby channel creates a room for the member and moves them in; the room is
 * deleted when the last person leaves. The owner (or staff) can rename it, set a user limit, lock or unlock it and
 * remove someone; when the owner leaves, someone still inside can claim it. The owner gets no Discord permissions
 * of their own: every change goes through the bot, which checks who asks.
 */
public class VoiceCommand extends ListenerAdapter implements BotCommand, SlashCapable {

    public static final String MODULE = "voice";
    public static final String NAME_TEMPLATE = "voice.name-template";

    private final Database db;
    private final GuildConfig config;
    private final GuildModules modules;
    private final DiscordAudit audit;
    private final Supplier<JDA> jda;
    private volatile Supplier<List<String>> playing;

    public VoiceCommand(Database db, GuildConfig config, GuildModules modules, DiscordAudit audit, Supplier<JDA> jda) {
        this.db = db;
        this.config = config;
        this.modules = modules;
        this.audit = audit;
        this.jda = jda;
    }

    @Override public String getName() { return "voice"; }
    @Override public String getDescription() { return "Temporary voice rooms: set the lobby, and control your own room"; }
    @Override public String getUsage() { return "/voice <setup|name|limit|lock|unlock|kick|claim|transfer>"; }
    @Override public String getExample() { return "/voice limit users:4"; }
    @Override public String getCategory() { return "Community"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        event.replyPrivate("Please use the slash command: " + getUsage());
    }

    @Override
    public CommandData getSlashData() {
        return Commands.slash("voice", "Temporary voice rooms: set the lobby, and control your own room").addSubcommands(
                new SubcommandData("setup", "Choose the lobby voice channel that creates rooms").addOptions(
                        new OptionData(OptionType.CHANNEL, "lobby", "Joining this voice channel creates a room", true),
                        new OptionData(OptionType.CHANNEL, "category", "Category for new rooms (default: the lobby's)", false),
                        new OptionData(OptionType.STRING, "name", "Room name; {name} is the owner (default: {name}'s room)", false)
                                .setMaxLength(90)),
                new SubcommandData("name", "Rename your room").addOptions(
                        new OptionData(OptionType.STRING, "text", "New name", true).setMaxLength(VoiceRules.MAX_NAME)),
                new SubcommandData("limit", "Set how many people fit in your room").addOptions(
                        new OptionData(OptionType.INTEGER, "users", "0 = no limit", true).setRequiredRange(0, VoiceRules.MAX_LIMIT)),
                new SubcommandData("lock", "Only people already inside can stay; nobody new can join"),
                new SubcommandData("unlock", "Let everyone join your room again"),
                new SubcommandData("kick", "Remove someone from your room and keep them out").addOptions(
                        new OptionData(OptionType.USER, "user", "Who", true)),
                new SubcommandData("claim", "Take over a room whose owner left"),
                new SubcommandData("who", "See who is in a voice call and who is playing"),
                new SubcommandData("transfer", "Give your room to someone inside it").addOptions(
                        new OptionData(OptionType.USER, "user", "New owner", true)));
    }

    /** @param players the Minecraft names of those playing; may block */
    public void playing(Supplier<List<String>> players) {
        this.playing = players;
    }

    private void who(SlashCommandInteractionEvent event, Guild guild, Member asker) {
        StringBuilder out = new StringBuilder("**In voice**\n");
        int before = out.length();
        for (VoiceChannel channel : guild.getVoiceChannels()) {
            // Only rooms the asker can see anyway.
            if (!asker.hasPermission(channel, Permission.VIEW_CHANNEL)) continue;
            List<String> names = channel.getMembers().stream().filter(m -> !m.getUser().isBot()).map(Member::getAsMention).toList();
            if (!names.isEmpty()) out.append("<#").append(channel.getId()).append(">: ").append(String.join(", ", names)).append('\n');
        }
        if (out.length() == before) out.append("Nobody.\n");
        Supplier<List<String>> players = playing;
        out.append("\n**Playing Minecraft**\n");
        try {
            List<String> names = players == null ? List.of() : players.get();
            out.append(names.isEmpty() ? "Nobody." : com.mcserver.discordbot.bridge.BridgeFormat.escapeMarkdown(String.join(", ", names)));
        } catch (RuntimeException e) {
            out.append("The server did not answer.");
        }
        String text = out.length() > 2000 ? out.substring(0, 1999) + "…" : out.toString();
        Interactions.reply(event, text);
    }

    private String owner(String channelId) {
        return db.queryOne("SELECT owner_id FROM dc_temp_voice WHERE channel_id = ?", r -> r.getString(1), channelId);
    }

    @Override
    public void executeSlash(SlashCommandInteractionEvent event) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (guild == null || member == null) return;
        String sub = event.getSubcommandName() == null ? "" : event.getSubcommandName();
        if (sub.equals("who")) {
            who(event, guild, member);
            return;
        }
        if (sub.equals("setup")) {
            if (!Staff.isManager(member)) {
                Interactions.reply(event, "You need the Manage Server permission to set up voice rooms.");
                return;
            }
            GuildChannel lobby = event.getOption("lobby", OptionMapping::getAsChannel);
            GuildChannel category = event.getOption("category", OptionMapping::getAsChannel);
            if (!(lobby instanceof VoiceChannel)) {
                Interactions.reply(event, "The lobby must be a voice channel.");
                return;
            }
            if (category != null && !(category instanceof Category)) {
                Interactions.reply(event, "The category must be a channel category.");
                return;
            }
            config.set(guild.getId(), VoiceRules.LOBBY, lobby.getId());
            config.set(guild.getId(), VoiceRules.CATEGORY, category == null ? "" : category.getId());
            config.set(guild.getId(), NAME_TEMPLATE, event.getOption("name", "", OptionMapping::getAsString));
            audit.record(guild.getId(), member.getId(), "voice.setup", lobby.getId(), "");
            Interactions.reply(event, "Joining " + lobby.getAsMention() + " now creates a room. I need Manage Channels, Move Members and"
                    + " Manage Permissions there.");
            return;
        }
        GuildVoiceState state = member.getVoiceState();
        AudioChannel room = state == null ? null : state.getChannel();
        String ownerId = room == null ? null : owner(room.getId());
        if (!(room instanceof VoiceChannel voice) || ownerId == null) {
            Interactions.reply(event, "Join your temporary voice room first.");
            return;
        }
        boolean isOwner = member.getId().equals(ownerId);
        boolean staff = Staff.isStaff(member, config);
        if (sub.equals("claim")) {
            boolean ownerInside = voice.getMembers().stream().anyMatch(m -> m.getId().equals(ownerId));
            if (!VoiceRules.mayClaim(ownerInside, true) && !staff) {
                Interactions.reply(event, "The owner is still in this room.");
                return;
            }
            setOwner(voice, member);
            Interactions.reply(event, "This room is yours now.");
            return;
        }
        if (!VoiceRules.mayControl(isOwner, staff)) {
            Interactions.reply(event, "Only the room owner can do that.");
            return;
        }
        switch (sub) {
            case "name" -> {
                String name = VoiceRules.roomName(event.getOption("text", OptionMapping::getAsString), member.getEffectiveName());
                voice.getManager().setName(name).queue(ok -> Interactions.reply(event, "Renamed. (Discord allows two renames per ten minutes.)"),
                        err -> Interactions.reply(event, "Couldn't rename: " + err.getMessage()));
            }
            case "limit" -> {
                int limit = VoiceRules.limit(event.getOption("users", 0L, OptionMapping::getAsLong));
                if (limit < 0) {
                    Interactions.reply(event, "The limit must be 0 to 99.");
                    return;
                }
                voice.getManager().setUserLimit(limit).queue(ok -> Interactions.reply(event, limit == 0 ? "No user limit." : "Limit: " + limit + "."),
                        err -> Interactions.reply(event, "Couldn't change it: " + err.getMessage()));
            }
            case "lock", "unlock" -> {
                boolean lock = sub.equals("lock");
                var action = voice.upsertPermissionOverride(guild.getPublicRole());
                (lock ? action.deny(Permission.VOICE_CONNECT) : action.clear(Permission.VOICE_CONNECT)).queue(ok -> {
                    if (lock) {
                        for (Member inside : voice.getMembers()) {
                            voice.upsertPermissionOverride(inside).grant(Permission.VOICE_CONNECT).queue(x -> { }, e -> { });
                        }
                    }
                    Interactions.reply(event, lock ? "Locked: only people inside now can rejoin." : "Unlocked.");
                }, err -> Interactions.reply(event, "Couldn't change it: " + err.getMessage()));
            }
            case "kick" -> {
                Member target = event.getOption("user", OptionMapping::getAsMember);
                if (target == null || target.getId().equals(member.getId())) {
                    Interactions.reply(event, "Pick someone else in this server.");
                    return;
                }
                if (Staff.isStaff(target, config) && !staff) {
                    Interactions.reply(event, "You can't remove staff from your room.");
                    return;
                }
                voice.upsertPermissionOverride(target).deny(Permission.VOICE_CONNECT).queue(x -> { }, e -> { });
                if (voice.getMembers().contains(target)) guild.kickVoiceMember(target).queue(x -> { }, e -> { });
                audit.record(guild.getId(), member.getId(), "voice.kick", voice.getId(), target.getId());
                Interactions.reply(event, target.getEffectiveName() + " can't join this room any more.");
            }
            case "transfer" -> {
                Member target = event.getOption("user", OptionMapping::getAsMember);
                if (target == null || !voice.getMembers().contains(target) || target.getUser().isBot()) {
                    Interactions.reply(event, "The new owner must be in the room.");
                    return;
                }
                setOwner(voice, target);
                Interactions.reply(event, target.getEffectiveName() + " owns this room now.");
            }
            default -> Interactions.reply(event, "Please pick a subcommand.");
        }
    }

    private void setOwner(VoiceChannel voice, Member owner) {
        db.update("UPDATE dc_temp_voice SET owner_id = ? WHERE channel_id = ?", owner.getId(), voice.getId());
        audit.record(voice.getGuild().getId(), owner.getId(), "voice.owner", voice.getId(), "");
    }

    @Override
    public void onGuildVoiceUpdate(GuildVoiceUpdateEvent event) {
        Guild guild = event.getGuild();
        if (!modules.isOn(guild.getId(), MODULE)) return;
        AudioChannel left = event.getChannelLeft();
        if (left != null && owner(left.getId()) != null && left.getMembers().isEmpty()) {
            removeRoom(left);
        }
        AudioChannel joined = event.getChannelJoined();
        if (joined == null || !joined.getId().equals(config.id(guild.getId(), VoiceRules.LOBBY))) return;
        Member member = event.getMember();
        if (member.getUser().isBot()) return;
        Member self = guild.getSelfMember();
        if (!self.hasPermission(Permission.MANAGE_CHANNEL, Permission.VOICE_MOVE_OTHERS)) return;
        Category category = config.category(guild, VoiceRules.CATEGORY);
        if (category == null) category = joined.getParentCategory();
        String name = VoiceRules.roomName(config.text(guild.getId(), NAME_TEMPLATE, ""), member.getEffectiveName());
        var create = category != null ? category.createVoiceChannel(name) : guild.createVoiceChannel(name);
        create.addMemberPermissionOverride(self.getIdLong(), EnumSet.of(Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT,
                        Permission.MANAGE_CHANNEL, Permission.VOICE_MOVE_OTHERS, Permission.MANAGE_PERMISSIONS), EnumSet.noneOf(Permission.class))
                .reason("Temporary voice room for " + member.getUser().getName())
                .queue(room -> {
                    db.update("INSERT INTO dc_temp_voice(channel_id, guild_id, owner_id, created_at) VALUES (?, ?, ?, ?)",
                            room.getId(), guild.getId(), member.getId(), System.currentTimeMillis() / 1000);
                    guild.moveVoiceMember(member, room).queue(ok -> { }, err -> {
                        if (room.getMembers().isEmpty()) removeRoom(room);
                    });
                }, err -> { });
    }

    private void removeRoom(AudioChannel room) {
        db.update("DELETE FROM dc_temp_voice WHERE channel_id = ?", room.getId());
        room.delete().reason("Temporary voice room is empty").queue(ok -> { }, err -> { });
    }

    /** Removes rooms that emptied or vanished while the bot was away. Runs on the timer thread. */
    public void cleanup() {
        JDA current = jda.get();
        if (current == null || current.getStatus() != JDA.Status.CONNECTED) return;
        List<String[]> rows = db.query("SELECT channel_id, guild_id FROM dc_temp_voice WHERE created_at < ?", r -> new String[] {r.getString(1), r.getString(2)},
                System.currentTimeMillis() / 1000 - 60); // a room younger than a minute may still be waiting for its owner
        for (String[] row : rows) {
            Guild guild = current.getGuildById(row[1]);
            if (guild == null) continue;
            if (!modules.isOn(guild.getId(), MODULE)) continue;
            VoiceChannel room = guild.getVoiceChannelById(row[0]);
            if (room == null) {
                db.update("DELETE FROM dc_temp_voice WHERE channel_id = ?", row[0]);
            } else if (room.getMembers().isEmpty()) {
                removeRoom(room);
            }
        }
    }
}
