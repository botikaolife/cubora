package com.mcserver.discordbot.commands;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Slash-option declarations for every prefix-style command, so all of them are
 * available as {@code /commands} without each one implementing
 * {@link SlashCapable}.
 *
 * The ORDER of options in a spec is the order of the matching {@code args[]}
 * for the prefix command (see {@link SlashContext#from}) - keep them in sync
 * with the command's usage string. Discord also requires required options to
 * come before optional ones, which {@code SlashSpecsTest} checks.
 *
 * Commands that implement {@link SlashCapable} (help, stats, ping, rank,
 * leaderboard, ticket) describe themselves and are intentionally absent here.
 */
public final class SlashSpecs {

    private static final Pattern NAME = Pattern.compile("^[\\w-]{1,32}$");

    public record Opt(OptionType type, String name, String description, boolean required,
                      List<String> choices, Long min, Long max) { }

    public record Spec(List<Opt> options) { }

    private static final Map<String, Spec> SPECS = new LinkedHashMap<>();

    static {
        // Moderation
        put("kick", user("user", "Member to kick", true), text("reason", "Why", false));
        put("ban", user("user", "Member to ban", false), text("user_id", "User ID (for someone who already left)", false),
                text("reason", "Why", false));
        put("unban", text("user_id", "ID of the user to unban", true), text("reason", "Why", false));
        put("mute", user("user", "Member to time out", true), whole("minutes", "Minutes (max 28 days)", true, 1, 40320),
                text("reason", "Why", false));
        put("unmute", user("user", "Member to un-timeout", true));
        put("softban", user("user", "Member to softban", true), text("reason", "Why", false));
        put("massban", text("ids", "User IDs separated by spaces, optionally followed by a reason", true));
        put("warn", user("user", "Member to warn", true), text("reason", "Why", false));
        put("warnings", user("user", "Member to look up (defaults to you)", false));
        put("clearwarns", user("user", "Member whose warnings to clear", true));
        put("modlogs", user("user", "Member to look up (defaults to you)", false));
        put("clear", whole("amount", "How many messages to delete (1-100)", true, 1, 100));
        put("purge", user("user", "Member whose messages to delete", true), whole("amount", "How many (1-100)", true, 1, 100));
        put("lock");
        put("unlock");
        put("lockdown");
        put("unlockdown");
        put("slowmode", whole("seconds", "Seconds between messages (0 disables)", true, 0, 21600));
        put("nick", user("user", "Member to rename", true), text("nickname", "New nickname (omit to reset)", false));
        put("role", choice("action", "Add or remove the role", true, "add", "remove"), user("user", "Member", true),
                role("role", "Role to add or remove", true));
        put("announce", channel("channel", "Where to post", true), text("message", "The announcement", true));

        // Utility
        put("uptime");
        put("invite");
        put("roleinfo", role("role", "Role to look up", true));
        put("channelinfo", channel("channel", "Channel to look up (defaults to this one)", false));
        put("poll", text("poll", "Question | option 1 | option 2 ...", true));
        put("remindme", text("time", "When: 10m, 2h or 1d", true), text("message", "What to remind you about", true));
        put("suggest", text("idea", "Your suggestion", true));
        put("report", user("user", "Member to report", true), text("reason", "What happened", true));
        put("afk", text("reason", "Why you're away", false));
        put("rules", choice("action", "What to do (staff only except view)", false, "view", "add", "edit", "remove", "set", "post"),
                whole("number", "Rule number (edit, remove) or page (view)", false, 1, 999),
                text("text", "Rule text (add, edit) or all rules separated by | (set)", false),
                channel("channel", "Channel to post the rules in (post)", false));
        put("bridge", channel("channel", "Channel to bridge Minecraft chat with", false),
                choice("event", "What to switch on or off", false, "chat", "join-quit", "deaths", "advancements", "server", "discord"),
                choice("state", "off alone removes the channel; with an event, on or off", false, "on", "off"));
        put("pvp", choice("state", "Turn PvP on or off (leave empty to see yours)", false, "on", "off"));

        // Fun
        put("8ball", text("question", "Your question", true));
        put("coinflip");
        put("joke");
        put("meme");
        put("quote");
        put("serverinfo");
        put("dice", whole("sides", "Number of sides (default 6)", false, 2, 1000));
        put("avatar", user("user", "Member (defaults to you)", false));
        put("userinfo", user("user", "Member (defaults to you)", false));
        put("rps", choice("choice", "Your move", true, "rock", "paper", "scissors"));
        put("ship", user("first", "First member", true), user("second", "Second member", true));
        put("battle", user("first", "Who to battle", true), user("second", "Optional: pit them against the first member instead of you", false));

        // Community (Manage Server is checked inside the commands)
        for (String kind : new String[] {"welcome", "goodbye"}) {
            put(kind, choice("action", "What to do", true, "status", "on", "off", "channel", "message", "embed", "plain", "test", "reset", "linkhint", "picture"),
                    channel("channel", "Channel (for channel)", false), text("message", "Message text (for message), or picture: on, off, preview, a style, title ...", false));
        }
        put("autorole", choice("action", "What to do", true, "status", "on", "off", "member", "bot", "nobot", "exclude", "include"),
                role("role", "Role (for member / bot)", false), user("user", "Member (for exclude / include)", false));
        put("linkedrole", choice("action", "What to do", true, "status", "set", "off", "create", "sync"),
                role("role", "Role (for set)", false));
        put("automod", choice("action", "What to do", true, "status", "on", "off", "staff", "rule", "actions", "set", "word-add", "word-remove",
                        "words", "exempt-role", "exempt-channel", "log"),
                text("name", "Rule or setting name, or the word", false),
                text("value", "on/off, a number, or actions (delete, warn, timeout, log)", false),
                role("role", "Role (for exempt-role)", false), channel("channel", "Channel (for exempt-channel / log)", false));

        put("support", choice("action", "What to do", true, "status", "suggestion-channel", "suggestion-cooldown", "report-cooldown", "ticket-limit"),
                channel("channel", "Channel (for suggestion-channel)", false),
                text("value", "A number of seconds or tickets, or default to go back to the default", false));

        // Server administration (permission tiers are checked inside the commands, not by Discord)
        put("server", choice("action", "What to do", true, "status", "save", "stop", "restart", "cancel", "broadcast"),
                whole("minutes", "Minutes before stop/restart (0-60, default 0)", false, 0, 60),
                text("text", "Message (for broadcast)", false));
        put("players");
        put("playerinfo", user("user", "Linked Discord user to look up", false), text("name", "Minecraft username", false));
        put("say", text("message", "What to say in Minecraft chat", true));
        put("mckick", text("name", "Minecraft username", true), text("reason", "Why", false));
        put("mcban", text("name", "Minecraft username", true), text("reason", "Why", false));
        put("mcunban", text("name", "Minecraft username", true));
        put("mcbanlist");
        put("world", choice("action", "What to do", true, "time", "weather", "difficulty", "seed", "worlds"),
                text("value", "time: day/night/0-24000, weather: clear/rain/thunder, difficulty: peaceful/easy/normal/hard", false));
        put("whitelist", choice("action", "What to do", true, "add", "remove", "list", "on", "off"),
                text("name", "Minecraft username (for add/remove)", false));
    }

    private SlashSpecs() { }

    private static void put(String name, Opt... options) {
        SPECS.put(name, new Spec(List.of(options)));
    }

    private static Opt user(String name, String description, boolean required) {
        return new Opt(OptionType.USER, name, description, required, List.of(), null, null);
    }

    private static Opt role(String name, String description, boolean required) {
        return new Opt(OptionType.ROLE, name, description, required, List.of(), null, null);
    }

    private static Opt channel(String name, String description, boolean required) {
        return new Opt(OptionType.CHANNEL, name, description, required, List.of(), null, null);
    }

    private static Opt text(String name, String description, boolean required) {
        return new Opt(OptionType.STRING, name, description, required, List.of(), null, null);
    }

    private static Opt choice(String name, String description, boolean required, String... choices) {
        return new Opt(OptionType.STRING, name, description, required, List.of(choices), null, null);
    }

    private static Opt whole(String name, String description, boolean required, long min, long max) {
        return new Opt(OptionType.INTEGER, name, description, required, List.of(), min, max);
    }

    /** The spec for a prefix-style command, or null if it has none (e.g. it is natively slash-capable). */
    public static Spec get(String commandName) {
        return SPECS.get(commandName);
    }

    public static Set<String> names() {
        return SPECS.keySet();
    }

    /** True if Discord would accept this as a command or option name. */
    public static boolean isValidName(String name) {
        return name != null && NAME.matcher(name).matches() && name.equals(name.toLowerCase());
    }

    /** How many slash commands exist in the code: those declared here plus the ones that describe themselves. */
    public static int totalCommands() {
        return SPECS.size() + SlashText.NATIVE_COMMANDS.size();
    }

    /**
     * Builds the Discord slash-command definition for a prefix-style command that has a spec. A description over
     * Discord's limit is cut through {@link SlashText#fit}, which reports it to {@code warn}; it is never cut silently.
     */
    public static SlashCommandData toCommandData(BotCommand command, Spec spec, Consumer<String> warn) {
        SlashCommandData data = Commands.slash(command.getName(),
                SlashText.fit("/" + command.getName(), command.getDescription(), warn));
        List<OptionData> options = new ArrayList<>();
        for (Opt opt : spec.options()) {
            OptionData option = new OptionData(opt.type(), opt.name(),
                    SlashText.fit("/" + command.getName() + " option " + opt.name(), opt.description(), warn), opt.required());
            for (String choice : opt.choices()) {
                option.addChoice(choice, choice);
            }
            if (opt.type() == OptionType.INTEGER && opt.min() != null && opt.max() != null) {
                option.setRequiredRange(opt.min(), opt.max());
            }
            if (opt.type() == OptionType.CHANNEL) {
                option.setChannelTypes(ChannelType.TEXT);
            }
            options.add(option);
        }
        if (!options.isEmpty()) data.addOptions(options);
        // Staff setup: members do not need it in their command list.
        if (command.getName().equals("linkedrole")) {
            data.setDefaultPermissions(DefaultMemberPermissions.enabledFor(Permission.MANAGE_SERVER));
        }
        return data;
    }
}
