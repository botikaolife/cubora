package com.mcserver.discordbot.setup;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every role, category and channel {@code /setup} can make, and for whom. The answers ({@link SetupChoices}) pick
 * the parts, a {@link Look} gives them their names, emojis and colours, and {@link #compose} returns an ordinary
 * {@link Theme} for the planner and the builder. Pure data and rules, no Discord types.
 */
public final class Blueprint {

    /** Who the Discord server is for. */
    public enum Audience {
        FRIENDS("friends", "👋", "My friends", "A small private place. Few channels, no staff ranks you don't need."),
        COMMUNITY("community", "🌍", "A public server", "Anyone can join. Rules, help, suggestions and a staff area."),
        FANS("fans", "🎬", "My viewers", "For a channel or stream. Video news, clips, fan art and chat.");

        private final String key;
        private final String emoji;
        private final String label;
        private final String about;

        Audience(String key, String emoji, String label, String about) {
            this.key = key;
            this.emoji = emoji;
            this.label = label;
            this.about = about;
        }

        public String key() { return key; }
        public String emoji() { return emoji; }
        public String label() { return label; }
        public String about() { return about; }

        /** What is ticked before the admin changes anything. */
        public Set<String> usualUses() {
            return switch (this) {
                case FRIENDS -> ordered("bridge", "voice", "media");
                case COMMUNITY -> ordered("bridge", "voice", "tickets", "suggestions", "media", "events", "market");
                case FANS -> ordered("bridge", "voice", "suggestions", "media", "events");
            };
        }
    }

    public enum Size {
        SMALL("small", "🌱", "Up to 20 people", "Just the channels you will really use."),
        MEDIUM("medium", "🌳", "20 to 200 people", "More rooms, and moderators."),
        LARGE("large", "🏙️", "More than 200", "Everything, with helpers and extra voice rooms.");

        private final String key;
        private final String emoji;
        private final String label;
        private final String about;

        Size(String key, String emoji, String label, String about) {
            this.key = key;
            this.emoji = emoji;
            this.label = label;
            this.about = about;
        }

        public String key() { return key; }
        public String emoji() { return emoji; }
        public String label() { return label; }
        public String about() { return about; }
    }

    /** One thing the admin can tick under "What will you use?". The key is one of {@link Theme#FEATURES}. */
    public record Use(String key, String emoji, String label, String about) { }

    public static final List<Use> USES = List.of(
            new Use("bridge", "⛏️", "Minecraft chat", "Game chat and Discord chat in one channel"),
            new Use("voice", "🔊", "Voice rooms", "Places to talk while you play"),
            new Use("media", "📸", "Screenshots and clips", "A channel for pictures and videos"),
            new Use("suggestions", "💡", "Suggestions", "Members send ideas and vote"),
            new Use("tickets", "🎫", "Support tickets", "Private help from staff"),
            new Use("events", "🎉", "Events and giveaways", "News about what is coming up"),
            new Use("market", "💰", "Trading", "Buy and sell with other players"));

    private static final Set<Audience> ALL = Set.of(Audience.values());
    private static final Set<Audience> OPEN = Set.of(Audience.COMMUNITY, Audience.FANS);
    private static final Set<Audience> FANS_ONLY = Set.of(Audience.FANS);
    private static final Set<Audience> FRIENDS_ONLY = Set.of(Audience.FRIENDS);

    /** The key of the one shared chat channel. */
    public static final String CHAT = "chat";
    /** The category that holds it. */
    public static final String TALK = "talk";
    /** The category of the voice rooms, and its first room. */
    public static final String VOICE = "voice-rooms";
    public static final String FIRST_VOICE = "lounge";

    /** When a part is used: for these audiences, from this size up. */
    private record When(Set<Audience> audiences, Size from) {
        boolean fits(SetupChoices c) {
            return audiences.contains(c.audience()) && c.size().ordinal() >= from.ordinal();
        }
    }

    private record RolePart(String key, String name, String emoji, String color, boolean hoist, boolean staff,
                            List<String> permissions, When... when) { }

    private record ChannelPart(String key, String name, String emoji, Theme.Kind kind, Theme.Access access, String use,
                               String topic, When... when) { }

    private record CategoryPart(String key, String name, String emoji, Theme.Access access, List<ChannelPart> channels) { }

    private static final When ALWAYS = new When(ALL, Size.SMALL);
    private static final When OPEN_ALWAYS = new When(OPEN, Size.SMALL);
    private static final When FROM_MEDIUM = new When(ALL, Size.MEDIUM);
    private static final When FROM_LARGE = new When(ALL, Size.LARGE);

    private static final List<RolePart> ROLES = List.of(
            new RolePart("owner", "Owner", "👑", "#f1c40f", true, true, List.of(), ALWAYS),
            new RolePart("admin", "Admin", "🛡️", "#e74c3c", true, true,
                    List.of("MESSAGE_MANAGE", "KICK_MEMBERS", "BAN_MEMBERS", "MODERATE_MEMBERS", "VIEW_AUDIT_LOGS", "NICKNAME_MANAGE"), ALWAYS),
            new RolePart("moderator", "Moderator", "🔨", "#3498db", true, true,
                    List.of("MESSAGE_MANAGE", "KICK_MEMBERS", "MODERATE_MEMBERS"), OPEN_ALWAYS, FROM_MEDIUM),
            new RolePart("helper", "Helper", "🤝", "#1abc9c", true, true, List.of("MESSAGE_MANAGE"), FROM_LARGE),
            new RolePart("vip", "VIP", "💎", "#ffd54a", true, false, List.of(), OPEN_ALWAYS),
            new RolePart("linked", "Linked", "🔗", "#2ecc71", false, false, List.of(), ALWAYS),
            new RolePart("member", "Member", "🌿", "#a8b5c2", false, false, List.of(), ALWAYS),
            new RolePart("bot", "Bot", "🤖", "#9b59b6", false, false, List.of(), ALWAYS));

    private static final List<CategoryPart> CATEGORIES = List.of(
            new CategoryPart("info", "Start here", "📌", Theme.Access.PUBLIC, List.of(
                    read("welcome", "welcome", "👋", "", "Say hi to everyone who joins.", ALWAYS),
                    read("rules", "rules", "📜", "", "Short and fair. Read them once.", OPEN_ALWAYS, FROM_MEDIUM),
                    read("announcements", "announcements", "📣", "", "News about the server.", OPEN_ALWAYS, FROM_MEDIUM),
                    read("how-to-join", "how-to-join", "🧭", "", "How to get into the Minecraft server and link your account.", ALWAYS),
                    read("events", "events", "🎉", "events", "What is coming up.", ALWAYS),
                    read("giveaways", "giveaways", "🎁", "events", "Win something.", new When(OPEN, Size.MEDIUM)))),
            new CategoryPart("videos", "Channel", "🎬", Theme.Access.PUBLIC, List.of(
                    read("new-videos", "new-videos", "📺", "", "New videos land here.", new When(FANS_ONLY, Size.SMALL)),
                    read("live-now", "live-now", "🔴", "", "Streams that are on right now.", new When(FANS_ONLY, Size.SMALL)),
                    text("fan-art", "fan-art", "🎨", "", "Show what you made.", new When(FANS_ONLY, Size.SMALL)))),
            new CategoryPart(TALK, "Chat", "💬", Theme.Access.PUBLIC, List.of(
                    text(CHAT, "general", "💬", "", "The main chat. With Minecraft chat on, players in the game read and write here too.", ALWAYS),
                    text("media", "screenshots", "📸", "media", "Screenshots, clips and builds.", ALWAYS),
                    text("off-topic", "off-topic", "🎲", "", "Anything that is not Minecraft.", FROM_MEDIUM),
                    text("commands", "commands", "🤖", "", "Bot commands go here, so the chat stays clean.", OPEN_ALWAYS, FROM_MEDIUM))),
            new CategoryPart("game", "Minecraft", "⛏️", Theme.Access.PUBLIC, List.of(
                    text("coordinates", "coordinates", "📍", "", "Bases, farms and portals worth remembering.", new When(FRIENDS_ONLY, Size.SMALL)),
                    text("find-a-team", "find-a-team", "🤝", "", "Look for people to play with.", new When(OPEN, Size.MEDIUM)),
                    text("market", "market", "💰", "market", "Buy, sell and trade.", ALWAYS),
                    text("suggestions", "suggestions", "💡", "suggestions", "Ideas for the server. Send one with /suggest.", ALWAYS))),
            new CategoryPart("support", "Support", "🛟", Theme.Access.PUBLIC, List.of(
                    text("help", "help", "❓", "", "Ask, and somebody will answer.", OPEN_ALWAYS, FROM_MEDIUM),
                    text("tickets", "tickets", "🎫", "tickets", "Need staff in private? Open a ticket with /ticket.", ALWAYS))),
            new CategoryPart(VOICE, "Voice", "🔊", Theme.Access.PUBLIC, List.of(
                    voice(FIRST_VOICE, "Lounge", "🛋️", ALWAYS),
                    voice("mining", "Mining", "⛏️", ALWAYS),
                    voice("building", "Building", "🧱", FROM_MEDIUM),
                    voice("adventure", "Adventure", "🗺️", FROM_LARGE),
                    voice("afk", "AFK", "💤", FROM_MEDIUM))),
            new CategoryPart("staff", "Staff", "🔒", Theme.Access.STAFF, List.of(
                    staff("staff-chat", "staff-chat", "🗝️", "Only staff can see this.", OPEN_ALWAYS, FROM_MEDIUM),
                    staff("mod-logs", "mod-logs", "🧾", "Moderation and AutoMod.", OPEN_ALWAYS, FROM_MEDIUM),
                    staff("logs", "logs", "🗂️", "Everything that happens on this Discord server.", ALWAYS))));

    private Blueprint() { }

    private static ChannelPart text(String key, String name, String emoji, String use, String topic, When... when) {
        return new ChannelPart(key, name, emoji, Theme.Kind.TEXT, Theme.Access.PUBLIC, use, topic, when);
    }

    private static ChannelPart read(String key, String name, String emoji, String use, String topic, When... when) {
        return new ChannelPart(key, name, emoji, Theme.Kind.TEXT, Theme.Access.READ_ONLY, use, topic, when);
    }

    private static ChannelPart staff(String key, String name, String emoji, String topic, When... when) {
        return new ChannelPart(key, name, emoji, Theme.Kind.TEXT, Theme.Access.STAFF, "", topic, when);
    }

    private static ChannelPart voice(String key, String name, String emoji, When... when) {
        return new ChannelPart(key, name, emoji, Theme.Kind.VOICE, Theme.Access.PUBLIC, "voice", "", when);
    }

    private static boolean fits(SetupChoices choices, When... when) {
        for (When w : when) if (w.fits(choices)) return true;
        return false;
    }

    private static Set<String> ordered(String... keys) {
        return new LinkedHashSet<>(List.of(keys));
    }

    public static Set<String> roleKeys() {
        Set<String> keys = new LinkedHashSet<>();
        ROLES.forEach(r -> keys.add(r.key()));
        return keys;
    }

    /** Keys of every role, category and channel: what a look may give a name or an emoji. */
    public static Set<String> keys() {
        Set<String> keys = roleKeys();
        CATEGORIES.forEach(c -> {
            keys.add(c.key());
            c.channels().forEach(ch -> keys.add(ch.key()));
        });
        return keys;
    }

    /** One text channel, one voice room and one category heading as this look writes them, for the theme list. */
    public static String sample(Look look) {
        CategoryPart talk = CATEGORIES.stream().filter(c -> c.key().equals(TALK)).findFirst().orElseThrow();
        StringBuilder out = new StringBuilder("**").append(look.category(talk.key(), talk.emoji(), talk.name())).append("**");
        for (ChannelPart part : talk.channels().subList(0, 2)) out.append("  `").append(channelName(look, part)).append('`');
        return out.toString();
    }

    private static String channelName(Look look, ChannelPart part) {
        String styled = part.kind() == Theme.Kind.VOICE ? look.voice(part.key(), part.emoji(), part.name())
                : look.text(part.key(), part.emoji(), part.name());
        return Theme.channelName(styled, part.kind());
    }

    /** The server these answers and this look describe, before the admin's own renames. */
    public static Theme compose(SetupChoices choices, Look look) {
        List<Theme.RoleDef> roles = new ArrayList<>();
        for (RolePart part : ROLES) {
            if (!fits(choices, part.when())) continue;
            roles.add(new Theme.RoleDef(part.key(), look.role(part.key(), part.emoji(), part.name()),
                    look.roleColor(part.key(), part.color()), part.hoist(), part.staff(), part.permissions()));
        }
        List<Theme.CategoryDef> categories = new ArrayList<>();
        Set<String> kept = new LinkedHashSet<>();
        for (CategoryPart category : CATEGORIES) {
            List<Theme.ChannelDef> channels = new ArrayList<>();
            for (ChannelPart part : category.channels()) {
                if (!fits(choices, part.when()) || !(part.use().isEmpty() || choices.uses().contains(part.use()))) continue;
                channels.add(new Theme.ChannelDef(part.key(), channelName(look, part), part.kind(), part.topic(), part.access(), ""));
                kept.add(part.key());
            }
            if (channels.isEmpty()) continue;
            kept.add(category.key());
            categories.add(new Theme.CategoryDef(category.key(), look.category(category.key(), category.emoji(), category.name()),
                    category.access(), "", List.copyOf(channels)));
        }
        roles.forEach(r -> kept.add(r.key()));

        Map<String, String> bindings = new LinkedHashMap<>();
        bind(bindings, kept, "welcome-channel", "welcome");
        bind(bindings, kept, "goodbye-channel", "welcome");
        bind(bindings, kept, "rules-channel", "rules");
        if (choices.uses().contains("bridge")) bind(bindings, kept, "bridge-channel", CHAT);
        bind(bindings, kept, "log-channel", "mod-logs", "logs");
        bind(bindings, kept, "event-log-channel", "logs");
        bind(bindings, kept, "report-channel", "mod-logs", "logs");
        bind(bindings, kept, "suggestion-channel", "suggestions");
        if (kept.contains("tickets")) bind(bindings, kept, "ticket-category", "support");
        bind(bindings, kept, "ticket-staff-role", "moderator", "admin");
        bind(bindings, kept, "member-role", "member");
        bind(bindings, kept, "linked-role", "linked");
        bind(bindings, kept, "bot-role", "bot");

        ThemeRules.requireDistinctNames(roles, categories);
        return new Theme(look.id(), look.name(), look.description(), List.copyOf(roles), List.copyOf(categories), Map.copyOf(bindings));
    }

    /** Points the setting at the first of these parts that is being made. */
    private static void bind(Map<String, String> bindings, Set<String> kept, String setting, String... keys) {
        for (String key : keys) {
            if (kept.contains(key)) {
                bindings.put(setting, key);
                return;
            }
        }
    }
}
