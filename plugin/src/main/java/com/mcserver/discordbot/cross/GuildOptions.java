package com.mcserver.discordbot.cross;

import com.mcserver.discordbot.automod.Action;
import com.mcserver.discordbot.automod.AutoModConfig;
import com.mcserver.discordbot.automod.Rule;
import com.mcserver.discordbot.bridge.ChatBridge;
import com.mcserver.discordbot.bridge.ConsoleChannel;
import com.mcserver.discordbot.setup.ServerCounter;
import com.mcserver.discordbot.community.CommunitySettings;
import com.mcserver.discordbot.community.LinkedRoleCommand;
import com.mcserver.discordbot.community.WelcomePicture;
import com.mcserver.discordbot.guild.CommunityModules;
import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.guild.Staff;
import com.mcserver.discordbot.guild.antiraid.AntiRaidCommand;
import com.mcserver.discordbot.guild.apps.ApplicationCommand;
import com.mcserver.discordbot.guild.cases.CaseCommand;
import com.mcserver.discordbot.guild.events.EventCommand;
import com.mcserver.discordbot.guild.events.EventTime;
import com.mcserver.discordbot.guild.logs.LogType;
import com.mcserver.discordbot.guild.logs.LogsCommand;
import com.mcserver.discordbot.guild.starboard.StarboardRules;
import com.mcserver.discordbot.guild.status.StatusBoardCommand;
import com.mcserver.discordbot.guild.tickets.TicketDesk;
import com.mcserver.discordbot.guild.tickets.TicketForm;
import com.mcserver.discordbot.guild.verify.VerifyRules;
import com.mcserver.discordbot.guild.voice.VoiceCommand;
import com.mcserver.discordbot.settings.FeatureList;
import com.mcserver.discordbot.settings.ModuleRegistry;
import com.mcserver.discordbot.setup.SetupService;
import com.mcserver.discordbot.support.SupportSettings;
import com.mcserver.discordbot.support.TicketRules;
import com.mcserver.discordbot.support.UserCooldown;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What can be set for one Discord server, with plain names, limits and defaults: the same values as the bot's own
 * commands ({@code /logs}, {@code /welcome}, {@code /automod} and so on) write. The launcher and the game show this
 * list; {@link DiscordSettings} reads and writes the values. Pure.
 */
public final class GuildOptions {

    public enum Type { SWITCH, NUMBER, CHOICE, TEXT, CHANNEL, CATEGORY, ROLE, CHANNELS, ROLES }

    /** What a chosen channel or role is for, and so what has to be true of it. */
    public enum Use {
        ANY,
        /** The bot writes there. */
        POST,
        /** The bot writes there and only staff may read it. */
        STAFF,
        /** The bot gives this role to people. */
        GIVE
    }

    /**
     * @param key      the key in the settings table, or {@code feed.<kind>}
     * @param fallback what holds while nothing is stored; switches are {@code on} or {@code off}
     */
    public record Option(String key, String name, String about, Type type, String fallback, long min, long max, List<String> choices, Use use) { }

    /** @param module the module these belong to, or null when they always work */
    public record Group(String id, String name, String about, String module, List<Option> options) { }

    public static final String FEED = "feed.";
    static final String AUTOMOD = "automod.";
    private static final int MAX_WORDS = 1500;

    private static final List<Group> SETTINGS = List.of(
            group("bridge", "Shared chat", "The Discord channel that is one conversation with Minecraft.",
                    channel(ChatBridge.SETTING_KEY, "Channel for Minecraft chat", "", Use.POST),
                    on("bridge.server-silent", "Server online and offline without a sound", "For every Discord server.", false),
                    on("bridge.join-quit-silent", "Joins and leaves without a sound", "For every Discord server.", false),
                    on("bridge.world-tag", "Say which world a chat line came from", "A small line under it. For every Discord server.", true),
                    choice(ConsoleChannel.SETTING, "Console channel", ConsoleChannel.ABOUT, "off", List.of("off", "staff", "everyone"))),
            group(null, "Joining Minecraft", "Shown in the chat and at the top of the channel list. Everyone gets a message when it changes.",
                    text(SetupService.ADDRESS_KEY, "Server address", "What people type into Minecraft.", "", 100),
                    on(SetupService.ANSWERS_KEY, "Answer questions about the address", "When someone writes \"ip?\" or \"version?\", the bot replies.", true)),
            group(null, "Live status", "One message in the announcements channel that is edited while the server runs.",
                    on(ServerCounter.STATUS_KEY, "Keep the status message", "Needs a channel built by the setup.", true)),
            group(null, "Welcome and goodbye", "What the bot says when someone comes or goes. {name}, {mention}, {server} and {count} are filled in; \\n starts a new line.",
                    on("welcome.enabled", "Welcome new members", "", false),
                    channel("welcome.channel-id", "Welcome channel", "", Use.POST),
                    text("welcome.message", "Welcome text", "", CommunitySettings.DEFAULT_WELCOME, CommunitySettings.MAX_TEMPLATE_LENGTH),
                    on("welcome.embed", "Welcome in a frame", "", false),
                    on("welcome.link-hint", "Explain how to link Minecraft", "A short line under the welcome.", true),
                    on("welcome.picture", "Welcome picture", "With the member's avatar and name.", true),
                    choice("welcome.picture-style", "Style of the picture", "\"own\" is the file plugins/Cubora/welcome/background.png.", "grass", WelcomePicture.STYLES),
                    text("welcome.picture-title", "Title on the picture", "", CommunitySettings.DEFAULT_TITLE, 40),
                    on("goodbye.enabled", "Say goodbye", "", false),
                    channel("goodbye.channel-id", "Goodbye channel", "", Use.POST),
                    text("goodbye.message", "Goodbye text", "", CommunitySettings.DEFAULT_GOODBYE, CommunitySettings.MAX_TEMPLATE_LENGTH),
                    on("goodbye.embed", "Goodbye in a frame", "", false)),
            group(null, "Roles", "Roles the bot gives by itself, and who counts as staff.",
                    on(CommunitySettings.AUTOROLE_ENABLED, "Give new members a role", "", false),
                    role(CommunitySettings.AUTOROLE_MEMBER_ROLE, "Role for new members", ""),
                    role(CommunitySettings.AUTOROLE_BOT_ROLE, "Role for new bots", ""),
                    role(LinkedRoleCommand.SETTING_KEY, "Role for linked players", "For members who connected their Minecraft account."),
                    new Option(Staff.ROLES_KEY, "Staff roles", "They may work with tickets, applications and cases.", Type.ROLES, "", 0, 20, List.of(), Use.ANY)),
            group("logs", "Log", "What is written down, and where.", logs()),
            group("automod", "AutoMod", "Stops unwanted messages on Discord. Staff are never checked.", autoMod()),
            group("cases", "Moderation cases", "",
                    channel(CaseCommand.CHANNEL, "Channel for new cases", "", Use.POST),
                    channel("log-channel-id", "Channel for server commands", "Who used the bot's staff commands. AutoMod writes here too when it has no channel of its own.", Use.POST)),
            group("antiraid", "Raid protection", "When many accounts join at once.",
                    number(AntiRaidCommand.JOINS, "Joins that count as a raid", "", 10, 3, 100),
                    number(AntiRaidCommand.SECONDS, "Within this many seconds", "", 10, 2, 600),
                    choice(AntiRaidCommand.ACTION, "What the bot does", "\"kick\" removes accounts that are too young.", "alert", List.of("alert", "kick")),
                    number(AntiRaidCommand.YOUNG_DAYS, "Too young, in days", "", 7, 0, 365),
                    number(AntiRaidCommand.MINUTES, "How many minutes it lasts", "", 10, 1, 240),
                    channel(AntiRaidCommand.CHANNEL, "Channel for the warning", "", Use.POST)),
            group("verify", "Verification", "The button itself is posted with /verify on Discord.",
                    role(VerifyRules.ROLE, "Role for verified members", ""),
                    role(VerifyRules.UNVERIFIED_ROLE, "Role until then", "Taken away once they are verified."),
                    number(VerifyRules.MIN_ACCOUNT_DAYS, "Youngest account, in days", "0 lets every account in.", 0, 0, 365),
                    on(VerifyRules.REQUIRE_LINKED, "Only with a linked Minecraft account", "", false),
                    on(VerifyRules.QUESTION, "Ask a small sum first", "", false)),
            group("tickets", "Tickets", "The button itself is posted with /tickets panel on Discord.",
                    new Option("ticket-category-id", "Category for new tickets", "", Type.CATEGORY, "", 0, 0, List.of(), Use.ANY),
                    channel(TicketDesk.TRANSCRIPT_CHANNEL, "Channel for closed tickets", "They get a copy of the conversation.", Use.POST),
                    number(TicketDesk.RETENTION_DAYS, "Days copies are kept", "0 keeps them for good.", 30, 0, 3650),
                    on(TicketDesk.RATINGS, "Ask for a rating at the end", "", true),
                    number(SupportSettings.TICKET_MAX, "Open tickets for each member", "", TicketRules.DEFAULT_PER_MEMBER, 1, TicketRules.MAX_PER_MEMBER),
                    text(TicketDesk.FORM, "Questions in the form", "Up to " + TicketForm.MAX_QUESTIONS + ", with | between them.", TicketForm.DEFAULT_QUESTION, 300),
                    text(TicketDesk.TOPICS, "Topics to choose from", "Up to " + TicketForm.MAX_TOPICS + ", with | between them. Post the panel again to show them.", TicketForm.DEFAULT_TOPIC, 300)),
            group("suggestions", "Suggestions and reports", "",
                    channel(SupportSettings.SUGGESTION_CHANNEL, "Channel for suggestions", "Without one they appear where they were written.", Use.POST),
                    number(SupportSettings.SUGGESTION_COOLDOWN, "Seconds between two suggestions", "", SupportSettings.DEFAULT_SUGGESTION_COOLDOWN, 0, UserCooldown.MAX_SECONDS),
                    channel("report-channel-id", "Channel for reported members", "", Use.STAFF),
                    number(SupportSettings.REPORT_COOLDOWN, "Seconds between two reports", "", SupportSettings.DEFAULT_REPORT_COOLDOWN, 0, UserCooldown.MAX_SECONDS)),
            group("starboard", "Starboard", "",
                    channel(StarboardRules.CHANNEL, "Channel for the best messages", "", Use.POST),
                    number(StarboardRules.THRESHOLD, "Stars a message needs", "", 3, 1, 100),
                    text(StarboardRules.EMOJI, "Reaction that counts", "", StarboardRules.DEFAULT_EMOJI, 60),
                    new Option(StarboardRules.EXCLUDED, "Channels that are left out", "", Type.CHANNELS, "", 0, 50, List.of(), Use.ANY)),
            group("events", "Events", "",
                    text(EventTime.ZONE, "Time zone", "For example Europe/Budapest.", "UTC", 40),
                    number(EventCommand.REMINDER_MINUTES, "Reminder, minutes before", "0 sends none.", 15, 0, 1440)),
            group("applications", "Applications", "Forms are made with /application on Discord.",
                    channel(ApplicationCommand.REVIEW_CHANNEL, "Channel where staff decide", "", Use.POST)),
            group("voice", "Voice rooms", "The lobby is made with /voice setup on Discord.",
                    text(VoiceCommand.NAME_TEMPLATE, "Name of a new room", "{name} is the member.", "{name}'s room", 90)),
            group("statusboard", "Server status", "The message is posted with /statusboard on Discord.",
                    number(StatusBoardCommand.MINUTES, "Minutes between updates", "", 5, 2, 1440)),
            group("mcfeeds", "News from the game", "Where the bot posts what happens in Minecraft. News for staff needs a channel that only staff can read.", feeds()),
            group("eventcast", "Game events on Discord", "", channel(GameEventCommand.CHANNEL, "Channel for events and results", "", Use.POST)),
            group("opscast", "Server health on Discord", "", channel(OpsCommand.CHANNEL, "Channel for warnings", "", Use.STAFF)),
            group("autocast", "Automations on Discord", "",
                    channel(AutomationOnDiscord.POSTS, "Channel for posts", "", Use.POST),
                    channel(AutomationOnDiscord.ALERTS, "Channel for problems", "", Use.STAFF)),
            group("modsync", "Shared punishments", "Only linked players are affected.",
                    on(ModSync.BANS_TO_DISCORD, "Minecraft bans count on Discord", "", false),
                    on(ModSync.MUTES_TO_DISCORD, "Minecraft mutes count on Discord", "28 days at most.", false),
                    on(ModSync.BANS_TO_MINECRAFT, "Discord bans count in Minecraft", "", false),
                    on(ModSync.MUTES_TO_MINECRAFT, "Discord mutes count in Minecraft", "", false)),
            group("clansync", "Teams on Discord", "This is started with /team setup on Discord.",
                    on(ClanSync.CHAT, "Team chat goes both ways", "", true),
                    number(ClanSync.MIN_MEMBERS, "Members a team needs", "", 2, 1, 500),
                    on(ClanSync.DELETE, "Delete the channel of a team that ends", "With all its messages.", false)));

    private GuildOptions() { }

    /** Every group. Modules a Discord server can switch and that have nothing else to set are together at the end. */
    public static List<Group> groups(ModuleRegistry registry, List<String> switchable) {
        List<Group> out = new ArrayList<>();
        List<String> left = new ArrayList<>(switchable);
        for (Group g : SETTINGS) {
            if (g.module() == null || !left.remove(g.module())) {
                out.add(g);
                continue;
            }
            List<Option> all = new ArrayList<>(List.of(moduleSwitch(g.module(), g.name())));
            all.addAll(g.options());
            out.add(new Group(g.id(), g.name(), g.about(), g.module(), all));
        }
        List<Option> rest = left.stream().map(id -> {
            FeatureList.Feature f = FeatureList.of(registry.module(id));
            return new Option(GuildModules.KEY_PREFIX + id, f.name(), f.text(), Type.SWITCH, "on", 0, 0, List.of(), Use.ANY);
        }).toList();
        if (!rest.isEmpty()) out.add(new Group("more", "More features", "Switched for this Discord server only.", null, rest));
        return out;
    }

    static List<Group> settings() {
        return SETTINGS;
    }

    private static Option moduleSwitch(String module, String name) {
        return new Option(GuildModules.KEY_PREFIX + module, name + " on this Discord server", "Nothing is deleted when it is off.", Type.SWITCH, "on", 0, 0, List.of(), Use.ANY);
    }

    // ---- values

    /** The stored text as it is shown: {@code on}/{@code off} for switches, the default when nothing usable is stored. */
    static String shown(Option o, String stored) {
        if (stored == null || stored.isBlank() || o.type() == Type.CHANNEL && stored.equals(ChatBridge.OFF)) return o.fallback();
        String value = stored.trim();
        return switch (o.type()) {
            case SWITCH -> List.of("true", "on", "1").contains(value.toLowerCase(Locale.ROOT)) ? "on" : "off";
            case NUMBER -> value.matches("-?\\d{1,9}") && inside(o, Long.parseLong(value)) ? value : o.fallback();
            case CHOICE -> o.choices().contains(value) ? value : o.fallback();
            case CHANNEL, CATEGORY, ROLE -> GuildConfig.isId(value) ? value : "";
            case CHANNELS, ROLES -> String.join(",", ids(value));
            case TEXT -> value;
        };
    }

    /** What is stored, or why not. An empty value goes back to the default. */
    record Read(String value, String problem) { }

    static Read read(Option o, String text) {
        String value = text == null ? "" : text.replaceAll("\\R", "\\\\n").replaceAll("\\p{Cntrl}", " ").trim();
        if (value.isEmpty()) return new Read("", null);
        return switch (o.type()) {
            case SWITCH -> switch (value.toLowerCase(Locale.ROOT)) {
                case "on", "true" -> new Read("true", null);
                case "off", "false" -> new Read("false", null);
                default -> no("Use on or off.");
            };
            case NUMBER -> value.matches("-?\\d{1,9}") && inside(o, Long.parseLong(value)) ? new Read(String.valueOf(Long.parseLong(value)), null)
                    : no("Enter a whole number from " + o.min() + " to " + o.max() + ".");
            case CHOICE -> o.choices().contains(value.toLowerCase(Locale.ROOT)) ? new Read(value.toLowerCase(Locale.ROOT), null) : no("Use one of: " + String.join(", ", o.choices()) + ".");
            case CHANNEL, CATEGORY, ROLE -> GuildConfig.isId(value) ? new Read(value, null) : no("Choose one from the list.");
            case CHANNELS, ROLES -> {
                Set<String> ids = ids(value);
                yield Arrays.stream(value.split(",")).anyMatch(one -> !GuildConfig.isId(one.trim())) ? no("Choose from the list.")
                        : ids.size() > o.max() ? no("Choose at most " + o.max() + ".") : new Read(String.join(",", ids), null);
            }
            case TEXT -> text(o, value);
        };
    }

    private static Read text(Option o, String value) {
        if (value.length() > o.max()) return no("Use at most " + o.max() + " characters.");
        if (o.key().equals(EventTime.ZONE) && !EventTime.validZone(value)) return no("Unknown time zone. Write it like Europe/Budapest.");
        if (o.key().equals(TicketDesk.FORM)) return new Read(String.join(" | ", TicketForm.questions(parts(value, "\\|"))), null);
        if (o.key().equals(TicketDesk.TOPICS)) return new Read(String.join(" | ", TicketForm.topics(parts(value, "\\|"))), null);
        if (o.key().equals(AutoModConfig.K_WORDS)) return new Read(String.join(",", new LinkedHashSet<>(parts(value.toLowerCase(Locale.ROOT), ","))), null);
        if (o.key().endsWith(".actions")) {
            Set<Action> actions = Action.parseList(value);
            return actions == null || actions.isEmpty() ? no("Use delete, warn, timeout and log, with commas between them.") : new Read(Action.format(actions), null);
        }
        return new Read(value, null);
    }

    private static List<String> parts(String text, String between) {
        return Arrays.stream(text.split(between)).map(String::trim).filter(one -> !one.isEmpty()).toList();
    }

    private static Set<String> ids(String text) {
        Set<String> out = new LinkedHashSet<>();
        for (String one : text.split(",")) if (GuildConfig.isId(one.trim())) out.add(one.trim());
        return out;
    }

    private static boolean inside(Option o, long n) {
        return n >= o.min() && n <= o.max();
    }

    private static Read no(String problem) {
        return new Read(null, problem);
    }

    // ---- building the list

    private static Group group(String module, String name, String about, Option... options) {
        return new Group(module == null ? name.toLowerCase(Locale.ROOT).split(" ")[0] : module, name, about, module, List.of(options));
    }

    private static Option on(String key, String name, String about, boolean on) {
        return new Option(key, name, about, Type.SWITCH, on ? "on" : "off", 0, 0, List.of(), Use.ANY);
    }

    private static Option number(String key, String name, String about, long normal, long min, long max) {
        return new Option(key, name, about, Type.NUMBER, String.valueOf(normal), min, max, List.of(), Use.ANY);
    }

    private static Option choice(String key, String name, String about, String normal, List<String> choices) {
        return new Option(key, name, about, Type.CHOICE, normal, 0, 0, choices, Use.ANY);
    }

    private static Option text(String key, String name, String about, String normal, int max) {
        return new Option(key, name, about, Type.TEXT, normal, 0, max, List.of(), Use.ANY);
    }

    private static Option channel(String key, String name, String about, Use use) {
        return new Option(key, name, about, Type.CHANNEL, "", 0, 0, List.of(), use);
    }

    private static Option role(String key, String name, String about) {
        return new Option(key, name, about, Type.ROLE, "", 0, 0, List.of(), Use.GIVE);
    }

    private static Option[] logs() {
        List<Option> out = new ArrayList<>(List.of(channel(LogsCommand.CHANNEL, "Channel for the log", "", Use.POST),
                on(LogsCommand.CONSOLE, "Also show it on the server console", "", true)));
        for (LogType t : LogType.values()) out.add(on(t.settingKey(), t.description(), "", t.on()));
        return out.toArray(Option[]::new);
    }

    private static Option[] autoMod() {
        List<Option> out = new ArrayList<>(List.of(on(AutoModConfig.K_ENABLED, "Check messages", "", true),
                on(AutoModConfig.K_CHECK_STAFF, "Check staff messages too", "Off: the owner and staff can write anything.", false)));
        for (Rule r : Rule.values()) out.add(on(AutoModConfig.ruleEnabledKey(r), r.description(), "", AutoModConfig.defaultSetting(r).enabled()));
        out.add(text(AutoModConfig.K_WORDS, "Banned words", "With commas between them.", String.join(",", AutoModConfig.DEFAULT_WORDS), MAX_WORDS));
        out.add(channel(AutoModConfig.K_LOG_CHANNEL, "Channel for what AutoMod did", "", Use.POST));
        out.add(new Option(AutoModConfig.K_EXEMPT_ROLES, "Roles that are not checked", "", Type.ROLES, "", 0, 50, List.of(), Use.ANY));
        out.add(new Option(AutoModConfig.K_EXEMPT_CHANNELS, "Channels that are not checked", "", Type.CHANNELS, "", 0, 50, List.of(), Use.ANY));
        for (AutoModConfig.Threshold t : AutoModConfig.Threshold.values()) out.add(number(AutoModConfig.numberKey(t), limit(t), "", t.def, t.min, t.max));
        for (Rule r : Rule.values()) {
            out.add(text(AutoModConfig.ruleActionsKey(r), "What happens: " + r.description().toLowerCase(Locale.ROOT), "Any of delete, warn, timeout and log.",
                    Action.format(AutoModConfig.defaultSetting(r).actions()), 40));
        }
        return out.toArray(Option[]::new);
    }

    private static String limit(AutoModConfig.Threshold t) {
        return switch (t) {
            case SPAM_MESSAGES -> "Too many: this many messages";
            case SPAM_SECONDS -> "within this many seconds";
            case DUPLICATE_COUNT -> "Again and again: the same message this often";
            case DUPLICATE_SECONDS -> "within this many seconds of the first";
            case MENTIONS_MAX -> "Most mentions in one message";
            case CAPS_PERCENT -> "Percent of capital letters";
            case CAPS_MIN_LENGTH -> "Capitals count from this many letters";
            case REPEAT_COUNT -> "Repeats of one character or word";
            case WAVE_MEMBERS -> "The same message from this many members";
            case WAVE_SECONDS -> "within this many seconds of each other";
            case TIMEOUT_MINUTES -> "Minutes a timeout lasts";
        };
    }

    private static Option[] feeds() {
        return Arrays.stream(FeedKind.values()).map(k -> channel(FEED + k.name(), Character.toUpperCase(k.label().charAt(0)) + k.label().substring(1), "", k.staff() ? Use.STAFF : Use.POST))
                .toArray(Option[]::new);
    }
}
