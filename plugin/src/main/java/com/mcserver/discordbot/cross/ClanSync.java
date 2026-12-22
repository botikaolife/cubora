package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.bridge.BridgeFormat;
import com.mcserver.discordbot.bridge.BridgeInbound;
import com.mcserver.discordbot.bridge.BridgeThrottle;
import com.mcserver.discordbot.game.clan.ClanBook;
import com.mcserver.discordbot.game.clan.ClanBook.Clan;
import com.mcserver.discordbot.game.clan.ClanStore;
import com.mcserver.discordbot.game.clan.ClansModule;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.guild.RoleSafety;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.UserSnowflake;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.requests.ErrorResponse;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gives every clan a role and, if wanted, a private channel in servers that set it up, and passes clan chat both ways.
 * Minecraft decides who is in a clan; Discord only follows. The bot changes and deletes nothing but the roles and
 * channels it made itself. All looks run on the community timer thread, one after another.
 */
public final class ClanSync extends ListenerAdapter implements ClansModule.Relay {

    static final String ON = "clansync.on";
    static final String CATEGORY = "clansync.category";
    static final String CHANNELS = "clansync.channels";
    static final String CHAT = "clansync.chat";
    static final String DELETE = "clansync.delete-channels";
    static final String MIN_MEMBERS = "clansync.min-members";

    static final String MINECRAFT_MODULE = "clans";
    /** Roles and channels made in one look, so a server with many clans does not run into Discord's limits. */
    private static final int NEW_PER_LOOK = 3;
    /** Members Discord is asked about in one look. */
    private static final int ASKS_PER_LOOK = 40;
    private static final long ABSENT_SECONDS = 600;
    private static final int MAX_CHAT = 256;

    /** Where chat goes, worked out at each look so that a message needs no database. */
    private record Routes(Map<String, Long> clanOf, Map<Long, List<String>> channelsOf) { }

    private final CrossContext ctx;
    private final ClanSyncStore store;
    private final ClanStore clans;
    private final BridgeThrottle outbound = new BridgeThrottle(10, 1000);
    private final BridgeThrottle inbound = new BridgeThrottle(5, 2000);
    /** Linked clan members who are not in a server, with when to ask again. Key: server and account. */
    private final Map<String, Long> absent = new ConcurrentHashMap<>();
    /** The last thing that went wrong per server, for {@code /clan status}. */
    private final Map<String, String> problems = new ConcurrentHashMap<>();
    private volatile Routes routes = new Routes(Map.of(), Map.of());

    public ClanSync(CrossContext ctx, ClanSyncStore store, ClanStore clans) {
        this.ctx = ctx;
        this.store = store;
        this.clans = clans;
    }

    boolean setUp(String guildId) {
        return ctx.config.flag(guildId, ON, false);
    }

    String problem(String guildId) {
        return problems.get(guildId);
    }

    // ---- one look ----------------------------------------------------------------------------------------------------

    public void tick() {
        JDA jda = ctx.connected();
        if (jda == null || !ctx.running(CrossModules.CLANSYNC) || !ctx.running(MINECRAFT_MODULE)) return;
        ClanBook book = null;
        Map<String, Long> clanOf = new HashMap<>();
        Map<Long, List<String>> channelsOf = new HashMap<>();
        for (Guild guild : jda.getGuilds()) {
            String id = guild.getId();
            if (!ctx.modules.isOn(id, CrossModules.CLANSYNC) || !setUp(id)) continue;
            if (book == null) book = clans.load();
            problems.remove(id);
            look(guild, book);
            if (!ctx.config.flag(id, CHAT, true)) continue;
            for (ClanSyncStore.Link l : store.links(id)) {
                if (l.channelId().isEmpty()) continue;
                clanOf.put(l.channelId(), l.clanId());
                channelsOf.computeIfAbsent(l.clanId(), k -> new ArrayList<>()).add(l.channelId());
            }
        }
        routes = new Routes(clanOf, channelsOf);
    }

    /** What the bot lacks for this, or null. */
    static String missing(Guild guild, boolean channels) {
        Member self = guild.getSelfMember();
        if (!self.hasPermission(Permission.MANAGE_ROLES)) return "I need the Manage Roles permission.";
        return channels && !self.hasPermission(Permission.MANAGE_CHANNEL) ? "I need the Manage Channels permission." : null;
    }

    private void look(Guild guild, ClanBook book) {
        String id = guild.getId();
        boolean channels = ctx.config.flag(id, CHANNELS, true);
        String missing = missing(guild, channels);
        if (missing != null) {
            problems.put(id, missing);
            return;
        }
        Map<Long, ClanSyncStore.Link> links = new HashMap<>();
        for (ClanSyncStore.Link l : store.links(id)) {
            if (book.byId(l.clanId()) == null) guarded(guild, () -> end(guild, l));
            else links.put(l.clanId(), l);
        }
        long min = ctx.config.number(id, MIN_MEMBERS, 2, 1, 500);
        long max = ctx.game.settings().getInt("clansync.max-clans");
        int[] made = {0};
        int[] asked = {0};
        for (Clan c : book.all()) {
            ClanSyncStore.Link l = links.get(c.id);
            // A clan that has its role keeps it when members leave; only a new one has to be big enough.
            if (l == null && (c.members().size() < min || links.size() >= max || made[0] >= NEW_PER_LOOK)) continue;
            guarded(guild, () -> {
                ClanSyncStore.Link now = keep(guild, c, l, channels, made);
                links.put(c.id, now);
                members(guild, c, now, asked);
            });
        }
    }

    /** One clan failing must not stop the others. */
    private void guarded(Guild guild, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            problems.put(guild.getId(), CrossContext.clip("Discord refused something: " + e.getMessage(), 200));
        }
    }

    private static String channelName(Clan c) {
        return "clan-" + c.name.toLowerCase(Locale.ROOT);
    }

    /** Makes what is missing and renames what has an old name. */
    private ClanSyncStore.Link keep(Guild guild, Clan c, ClanSyncStore.Link link, boolean channels, int[] made) {
        String id = guild.getId();
        Role role = link == null ? null : guild.getRoleById(link.roleId());
        String channelId = link == null ? "" : link.channelId();
        if (role == null) {
            role = guild.createRole().setName(c.name).setPermissions(0L).setMentionable(false).reason("Clan role").complete();
            store.role(id, c.id, role.getId(), CrossContext.now()); // stored before anything else can fail
            made[0]++;
            ctx.auditSync(guild, "clansync.role-create", c.name, role.getId());
        } else if (!role.getName().equals(c.name) && guild.getSelfMember().canInteract(role)) {
            role.getManager().setName(c.name).reason("The clan was renamed").queue(ok -> { }, err -> { });
        }
        TextChannel channel = channelId.isEmpty() ? null : guild.getTextChannelById(channelId);
        if (channel == null && channels) {
            Category category = guild.getCategoryById(ctx.config.id(id, CATEGORY));
            if (category == null) {
                problems.put(id, "The category for clan channels is gone. Run /clan setup again.");
            } else {
                channel = guild.createTextChannel(channelName(c), category).reason("Clan channel")
                        .addRolePermissionOverride(guild.getPublicRole().getIdLong(), null, EnumSet.of(Permission.VIEW_CHANNEL))
                        .addRolePermissionOverride(role.getIdLong(), EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY), null)
                        .addMemberPermissionOverride(guild.getSelfMember().getIdLong(), EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND), null)
                        .complete();
                channelId = channel.getId();
                store.channel(id, c.id, channelId);
                ctx.auditSync(guild, "clansync.channel-create", c.name, channelId);
            }
        } else if (channel != null) {
            if (!channel.getName().equals(channelName(c))) channel.getManager().setName(channelName(c)).queue(ok -> { }, err -> { });
            if (channel.getPermissionOverride(role) == null) { // the role was made again
                channel.upsertPermissionOverride(role).grant(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY).queue(ok -> { }, err -> { });
            }
        }
        return new ClanSyncStore.Link(id, c.id, role.getId(), channelId);
    }

    /** What to change so that exactly the wanted accounts hold the role. Pure. */
    record Change(Set<String> give, Set<String> take) {
        static Change between(Set<String> wanted, Set<String> holders) {
            Set<String> give = new LinkedHashSet<>(wanted);
            give.removeAll(holders);
            Set<String> take = new LinkedHashSet<>(holders);
            take.removeAll(wanted);
            return new Change(give, take);
        }
    }

    private void members(Guild guild, Clan c, ClanSyncStore.Link link, int[] asked) {
        String id = guild.getId();
        Role role = guild.getRoleById(link.roleId());
        if (role == null) return; // made a moment ago and not known here yet; the next look goes on
        String problem = RoleSafety.problem(role); // each time: someone may have given the role power since
        if (problem != null) {
            problems.put(id, problem);
            return;
        }
        Set<String> wanted = new LinkedHashSet<>();
        for (UUID u : c.uuids()) {
            String discordId = ctx.links.getDiscordId(u);
            if (discordId != null) wanted.add(discordId);
        }
        Set<String> holders = store.holders(id, c.id);
        Change change = Change.between(wanted, holders);
        for (String who : change.take()) {
            guild.removeRoleFromMember(UserSnowflake.fromId(who), role).reason("Not in the clan any more").queue(
                    ok -> store.took(id, c.id, who), err -> { if (gone(err)) store.took(id, c.id, who); });
        }
        for (String who : change.give()) {
            Long until = absent.get(id + ":" + who);
            if (until != null && until > CrossContext.now()) continue;
            if (guild.getMemberById(who) == null && ++asked[0] > ASKS_PER_LOOK) break;
            CrossContext.Lookup found = CrossContext.member(guild, who);
            if (found.member() != null) give(guild, c.id, who, role);
            else if (found.known()) absent.put(id + ":" + who, CrossContext.now() + ABSENT_SECONDS);
        }
        for (String who : holders) { // left and came back, or lost it by hand
            Member m = wanted.contains(who) ? guild.getMemberById(who) : null;
            if (m != null && !m.getRoles().contains(role)) give(guild, c.id, who, role);
        }
    }

    private static boolean gone(Throwable error) {
        return error instanceof ErrorResponseException e && (e.getErrorResponse() == ErrorResponse.UNKNOWN_MEMBER
                || e.getErrorResponse() == ErrorResponse.UNKNOWN_USER || e.getErrorResponse() == ErrorResponse.UNKNOWN_ROLE);
    }

    private void give(Guild guild, long clanId, String who, Role role) {
        guild.addRoleToMember(UserSnowflake.fromId(who), role).reason("Clan member").queue(ok -> store.gave(guild.getId(), clanId, who), err -> { });
    }

    /** The clan has ended: its role goes. Its channel is kept for staff unless the server chose to delete it. */
    private void end(Guild guild, ClanSyncStore.Link l) {
        remove(guild, l, ctx.config.flag(guild.getId(), DELETE, false), "The clan was disbanded");
    }

    private void remove(Guild guild, ClanSyncStore.Link l, boolean deleteChannel, String reason) {
        Role role = guild.getRoleById(l.roleId());
        TextChannel channel = l.channelId().isEmpty() ? null : guild.getTextChannelById(l.channelId());
        String name = role == null ? "#" + l.clanId() : role.getName();
        if (role != null) role.delete().reason(reason).complete(); // everyone in the clan loses sight of the channel with it
        if (channel != null && deleteChannel) channel.delete().reason(reason).complete();
        else if (channel != null && channel.canTalk()) channel.sendMessage(reason + ". Only staff can see this channel now.").queue(ok -> { }, err -> { });
        store.forget(guild.getId(), l.clanId());
        ctx.auditSync(guild, "clansync.remove", name, channel == null ? "" : deleteChannel ? "channel deleted" : "channel kept");
    }

    /** Takes away everything the bot made here. Returns how many clans were removed. Timer thread. */
    int cleanUp(Guild guild, boolean deleteChannels) {
        int n = 0;
        for (ClanSyncStore.Link l : store.links(guild.getId())) {
            remove(guild, l, deleteChannels, "Clan roles were removed from this server");
            n++;
        }
        tick(); // forgets where chat went
        return n;
    }

    // ---- chat --------------------------------------------------------------------------------------------------------

    /** Minecraft to Discord. Main thread: nothing here waits. */
    @Override
    public void said(long clanId, String player, String text) {
        List<String> to = routes.channelsOf().get(clanId);
        JDA jda = to == null || !ctx.running(CrossModules.CLANSYNC) ? null : ctx.connected();
        if (jda == null) return;
        for (String id : to) {
            TextChannel channel = jda.getTextChannelById(id);
            if (channel == null || !ctx.modules.isOn(channel.getGuild().getId(), CrossModules.CLANSYNC) || !channel.canTalk()
                    || !outbound.allow(id, System.currentTimeMillis())) continue;
            channel.sendMessage(BridgeFormat.chat(player, text)).setAllowedMentions(List.<Message.MentionType>of()).queue(ok -> { }, err -> { });
        }
    }

    /** Discord to Minecraft: only from linked players who are in that clan, and not while they are muted in Minecraft. */
    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (!event.isFromGuild() || event.getAuthor().isBot() || event.isWebhookMessage()) return;
        Long clanId = routes.clanOf().get(event.getChannel().getId());
        if (clanId == null || !ctx.modules.isOn(event.getGuild().getId(), CrossModules.CLANSYNC) || !ctx.running(MINECRAFT_MODULE)) return;
        String author = event.getAuthor().getId();
        Message m = event.getMessage();
        String text = BridgeInbound.line(m.getContentDisplay(), m.getAttachments().size(), m.getStickers().size(), MAX_CHAT);
        if (text.isBlank() || !inbound.allow(author, System.currentTimeMillis())) return;
        ctx.run(() -> {
            CrossContext.Person p = ctx.byDiscord(author);
            if (p == null || muted(p.uuid())) return;
            Tasks.sync(ctx.plugin, () -> ctx.game.clans().fromDiscord(clanId, p.uuid(), p.name(), text));
        });
    }

    private boolean muted(UUID uuid) {
        if (!ctx.running("moderation")) return false;
        ctx.game.mod().load(uuid); // they may be offline in Minecraft, so read it now
        return ctx.game.mod().activeMute(uuid).isPresent();
    }

    @Override
    public void onGuildMemberJoin(GuildMemberJoinEvent event) {
        absent.remove(event.getGuild().getId() + ":" + event.getUser().getId());
    }
}
