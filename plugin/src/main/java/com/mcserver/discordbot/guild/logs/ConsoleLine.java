package com.mcserver.discordbot.guild.logs;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;

import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A log entry as one plain line: names instead of Discord's ids, no markdown, no line breaks. */
final class ConsoleLine {

    private static final Pattern MENTION = Pattern.compile("<(@&|@!?|#)(\\d{1,20})>");
    private static final int MAX = 600;

    private ConsoleLine() { }

    static String of(Guild guild, String title, String text) {
        return "[Discord] " + (guild.getJDA().getGuilds().size() > 1 ? plain(guild.getName(), id -> null) + ": " : "") + title + ": " + plain(text, mention -> name(guild, mention));
    }

    private static String name(Guild guild, String mention) {
        String id = mention.replaceAll("\\D", "");
        if (mention.startsWith("#")) {
            GuildChannel channel = guild.getGuildChannelById(id);
            return channel == null ? null : "#" + channel.getName();
        }
        if (mention.startsWith("@&")) {
            Role role = guild.getRoleById(id);
            return role == null ? null : "@" + role.getName();
        }
        Member member = guild.getMemberById(id);
        return member == null ? null : member.getUser().getName();
    }

    /** @param names gives the name for {@code #id}, {@code @id} or {@code @&id}, or null when it is gone */
    static String plain(String text, Function<String, String> names) {
        String line = MENTION.matcher(text).replaceAll(found -> {
            String name = names.apply(found.group(1) + found.group(2));
            return Matcher.quoteReplacement(name == null ? found.group(2) : name);
        });
        line = line.replaceAll("<t:(\\d+):R>", "").replaceAll("<t:(\\d+)(:\\w)?>", "")
                .replaceAll("\\(?\\[jump]\\(\\S+\\)\\)?", "").replace("**", "").replaceAll("(?m)^> ?", "")
                .replaceAll("([#@](\\S.*)) \\(\\2\\)", "$1")
                .replaceAll("[\\p{Cntrl}\\u2028\\u2029\\s]+", " ").strip();
        return line.length() > MAX ? line.substring(0, MAX) + "…" : line;
    }
}
