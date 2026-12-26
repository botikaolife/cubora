package com.mcserver.discordbot.automod;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.commands.CommandContext;
import com.mcserver.discordbot.community.ManageServerCheck;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * {@code /automod} - everything about automod in one command: master switch, each rule, its actions,
 * thresholds, banned words, exemptions and the log channel.
 */
public class AutoModCommand implements BotCommand {

    private final AutoModStore store;

    public AutoModCommand(AutoModStore store) {
        this.store = store;
    }

    @Override public String getName() { return "automod"; }
    @Override public String getDescription() { return "Configure automatic moderation (spam, invites, mentions, caps, banned words...)"; }
    @Override public String getUsage() { return "!automod <status|on|off|staff|rule|actions|set|word-add|word-remove|words|exempt-role|exempt-channel|log>"; }
    @Override public String getExample() { return "!automod rule invites on"; }
    @Override public String getCategory() { return "Moderation"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        if (!ManageServerCheck.allowed(event)) return;
        Guild guild = event.getGuild();
        String id = guild.getId();
        String action = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);

        switch (action) {
            case "status", "rules" -> event.replyPrivate(status(store.get(id)));
            case "on" -> {
                store.put(id, AutoModConfig.K_ENABLED, "true");
                event.replyPrivate("AutoMod is **on**. " + (store.get(id).checkStaff() ? "Staff are checked too."
                        : "Staff (server owner, Administrator, Manage Server, Manage Messages) are not checked. `automod staff on` checks them too."));
            }
            case "off" -> {
                store.put(id, AutoModConfig.K_ENABLED, "false");
                event.replyPrivate("AutoMod is **off**. Your rule settings are kept.");
            }
            case "staff" -> {
                if (args.length < 2 || !(args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("off"))) {
                    event.replyPrivate("Usage: `automod staff <on|off>`");
                    return;
                }
                boolean check = args[1].equalsIgnoreCase("on");
                store.put(id, AutoModConfig.K_CHECK_STAFF, String.valueOf(check));
                event.replyPrivate(check ? "Staff messages are **checked** too, yours included." : "Staff messages are **not checked**.");
            }
            case "rule" -> toggleRule(event, id, args);
            case "actions" -> setActions(event, id, args);
            case "set" -> setNumber(event, id, args);
            case "word-add", "word-remove" -> editWord(event, id, action, args);
            case "words" -> showWords(event, id, args);
            case "exempt-role" -> exemptRole(event, id);
            case "exempt-channel" -> exemptChannel(event, id);
            case "log" -> logChannel(event, id, args);
            default -> event.replyPrivate("Usage: `" + getUsage() + "`");
        }
    }

    private void toggleRule(CommandContext event, String guildId, String[] args) {
        Optional<Rule> rule = args.length > 1 ? Rule.byKey(args[1]) : Optional.empty();
        if (rule.isEmpty() || args.length < 3 || !(args[2].equalsIgnoreCase("on") || args[2].equalsIgnoreCase("off"))) {
            event.replyPrivate("Usage: `automod rule <" + ruleNames() + "> <on|off>`");
            return;
        }
        boolean on = args[2].equalsIgnoreCase("on");
        store.put(guildId, AutoModConfig.ruleEnabledKey(rule.get()), String.valueOf(on));
        event.replyPrivate("Rule **" + rule.get().key() + "** is **" + (on ? "on" : "off") + "**."
                + (store.get(guildId).enabled() ? "" : " (AutoMod itself is off: `automod on`.)"));
    }

    private void setActions(CommandContext event, String guildId, String[] args) {
        Optional<Rule> rule = args.length > 1 ? Rule.byKey(args[1]) : Optional.empty();
        if (rule.isEmpty() || args.length < 3) {
            event.replyPrivate("Usage: `automod actions <" + ruleNames() + "> <delete,warn,timeout,log>`");
            return;
        }
        Set<Action> actions = Action.parseList(String.join(",", Arrays.copyOfRange(args, 2, args.length)));
        if (actions == null || actions.isEmpty()) {
            event.replyPrivate("Actions can be `delete`, `warn`, `timeout` and `log`, separated by commas.");
            return;
        }
        store.put(guildId, AutoModConfig.ruleActionsKey(rule.get()), Action.format(actions));
        event.replyPrivate("Rule **" + rule.get().key() + "** now does: **" + Action.format(actions) + "**.");
    }

    private void setNumber(CommandContext event, String guildId, String[] args) {
        Optional<AutoModConfig.Threshold> setting = args.length > 1 ? AutoModConfig.Threshold.byKey(args[1]) : Optional.empty();
        if (setting.isEmpty() || args.length < 3) {
            event.replyPrivate("Usage: `automod set <setting> <number>`. Settings: " + settingNames());
            return;
        }
        AutoModConfig.Threshold t = setting.get();
        int value;
        try {
            value = Integer.parseInt(args[2].trim());
        } catch (NumberFormatException e) {
            event.replyPrivate("`" + args[2] + "` is not a number.");
            return;
        }
        if (value < t.min || value > t.max) {
            event.replyPrivate("`" + t.key + "` must be between " + t.min + " and " + t.max + ".");
            return;
        }
        store.put(guildId, AutoModConfig.numberKey(t), String.valueOf(value));
        event.replyPrivate("`" + t.key + "` is now **" + value + "**.");
    }

    private void editWord(CommandContext event, String guildId, String action, String[] args) {
        // The word would sit in the channel for everyone to read, so a typed (prefix) command is removed.
        event.deleteInvocation();
        String word = Arrays.stream(args).skip(1).collect(Collectors.joining(" ")).replace(",", " ").trim().toLowerCase(Locale.ROOT);
        if (word.isEmpty()) {
            event.replyPrivate("Usage: `automod " + action + " <word or phrase>`");
            return;
        }
        if (word.length() > 60) {
            event.replyPrivate("That is too long for a banned word (max 60 characters).");
            return;
        }
        Set<String> words = new LinkedHashSet<>(store.get(guildId).bannedWords());
        boolean changed = action.equals("word-add") ? words.add(word) : words.remove(word);
        if (!changed) {
            event.replyPrivate(action.equals("word-add") ? "That word is already on the list." : "That word is not on the list.");
            return;
        }
        store.put(guildId, AutoModConfig.K_WORDS, String.join(",", words));
        event.replyPrivate((action.equals("word-add") ? "Added to" : "Removed from") + " the banned list. It now has **" + words.size() + "** entr" + (words.size() == 1 ? "y" : "ies") + ".");
    }

    private void showWords(CommandContext event, String guildId, String[] args) {
        Set<String> words = store.get(guildId).bannedWords();
        if (!event.isSlash()) {
            event.replyPrivate("The banned list has **" + words.size() + "** entries. Use `/automod words` (slash) to see it privately.");
            return;
        }
        List<String> pages = WordPages.of(words);
        if (pages.isEmpty()) {
            event.replyPrivate("The banned list is empty. Add with `/automod word-add`.");
            return;
        }
        int page = 1;
        if (args.length > 1) {
            try {
                page = Math.max(1, Math.min(pages.size(), Integer.parseInt(args[1].trim())));
            } catch (NumberFormatException e) {
                page = 1;
            }
        }
        String more = pages.size() == 1 ? "" : "\nPage " + page + " of " + pages.size() + ": `/automod words name:<page>`.";
        event.replyPrivate("Banned list (" + words.size() + "): " + pages.get(page - 1) + more);
    }

    private void exemptRole(CommandContext event, String guildId) {
        if (event.getMentionedRoles().isEmpty()) {
            event.replyPrivate("Mention the role: `automod exempt-role @role` (run it again to remove it).");
            return;
        }
        Role role = event.getMentionedRoles().get(0);
        Set<String> roles = new LinkedHashSet<>(store.get(guildId).exemptRoleIds());
        boolean added = roles.add(role.getId());
        if (!added) roles.remove(role.getId());
        store.put(guildId, AutoModConfig.K_EXEMPT_ROLES, String.join(",", roles));
        event.replyPrivate(role.getAsMention() + (added ? " is now exempt from AutoMod." : " is no longer exempt."));
    }

    private void exemptChannel(CommandContext event, String guildId) {
        if (event.getMentionedTextChannels().isEmpty()) {
            event.replyPrivate("Mention the channel: `automod exempt-channel #channel` (run it again to remove it).");
            return;
        }
        TextChannel channel = event.getMentionedTextChannels().get(0);
        Set<String> channels = new LinkedHashSet<>(store.get(guildId).exemptChannelIds());
        boolean added = channels.add(channel.getId());
        if (!added) channels.remove(channel.getId());
        store.put(guildId, AutoModConfig.K_EXEMPT_CHANNELS, String.join(",", channels));
        event.replyPrivate(channel.getAsMention() + (added ? " is now exempt from AutoMod." : " is no longer exempt."));
    }

    private void logChannel(CommandContext event, String guildId, String[] args) {
        if (!event.getMentionedTextChannels().isEmpty()) {
            TextChannel channel = event.getMentionedTextChannels().get(0);
            if (!channel.canTalk()) {
                event.replyPrivate("I can't send messages in " + channel.getAsMention() + ".");
                return;
            }
            store.put(guildId, AutoModConfig.K_LOG_CHANNEL, channel.getId());
            event.replyPrivate("AutoMod logs go to " + channel.getAsMention() + ".");
            return;
        }
        if (args.length > 1 && args[1].equalsIgnoreCase("off")) {
            store.remove(guildId, AutoModConfig.K_LOG_CHANNEL);
            event.replyPrivate("AutoMod has its own log channel no more. It uses the server log channel if one is set.");
            return;
        }
        String current = store.get(guildId).logChannelId();
        event.replyPrivate(current.isBlank() ? "No AutoMod log channel. Use `automod log #channel`." : "AutoMod logs go to <#" + current + ">.");
    }

    private static String status(AutoModConfig cfg) {
        StringBuilder out = new StringBuilder("**AutoMod is " + (cfg.enabled() ? "on" : "off") + "**\n");
        for (Rule rule : Rule.values()) {
            AutoModConfig.RuleSetting setting = cfg.rule(rule);
            out.append(setting.enabled() ? "✅ " : "⬜ ").append("`").append(rule.key()).append("` → ")
                    .append(Action.format(setting.actions()))
                    .append(" - ").append(rule.description()).append('\n');
        }
        out.append("Spam: ").append(cfg.spamMessages()).append(" messages / ").append(cfg.spamSeconds()).append("s")
                .append(" | Duplicates: ").append(cfg.duplicateCount()).append(" in ").append(cfg.duplicateSeconds()).append("s")
                .append(" | Mentions: ").append(cfg.maxMentions()).append("+")
                .append(" | Caps: ").append(cfg.capsPercent()).append("% of ").append(cfg.capsMinLength()).append("+ letters")
                .append(" | Repeat: ").append(cfg.repeatCount())
                .append(" | Wave: ").append(cfg.waveMembers()).append(" members in ").append(cfg.waveSeconds()).append("s")
                .append(" | Timeout: ").append(cfg.timeoutMinutes()).append("m\n");
        out.append(cfg.checkStaff() ? "Staff are checked too.\n" : "Staff are NOT checked (`automod staff on` changes that).\n");
        out.append("Banned words: ").append(cfg.bannedWords().size())
                .append(" | Exempt roles: ").append(cfg.exemptRoleIds().size())
                .append(" | Exempt channels: ").append(cfg.exemptChannelIds().size())
                .append(" | Log: ").append(cfg.logChannelId().isBlank() ? "server log channel" : "<#" + cfg.logChannelId() + ">");
        return out.toString();
    }

    private static String ruleNames() {
        return Arrays.stream(Rule.values()).map(Rule::key).collect(Collectors.joining("|"));
    }

    private static String settingNames() {
        return Arrays.stream(AutoModConfig.Threshold.values()).map(t -> "`" + t.key + "` (" + t.min + "-" + t.max + ")").collect(Collectors.joining(", "));
    }
}
