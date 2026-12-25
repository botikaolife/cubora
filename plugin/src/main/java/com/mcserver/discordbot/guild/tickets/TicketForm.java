package com.mcserver.discordbot.guild.tickets;

import com.mcserver.discordbot.bridge.BridgeFormat;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure helpers for ticket forms, topics and transcripts. */
public final class TicketForm {

    /** Discord allows five inputs in a modal; their labels are at most 45 characters. */
    public static final int MAX_QUESTIONS = 5;
    public static final int MAX_LABEL = 45;
    /** Five topic buttons fit in one row. */
    public static final int MAX_TOPICS = 5;
    public static final int MAX_TOPIC = 40;
    public static final String DEFAULT_QUESTION = "What do you need help with?";
    public static final String DEFAULT_TOPIC = "Support";

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);

    private TicketForm() { }

    /** The questions to ask, cut to Discord's limits; never empty. */
    public static List<String> questions(List<String> configured) {
        List<String> out = new ArrayList<>();
        for (String q : configured) {
            String clean = q.trim();
            if (clean.isEmpty()) continue;
            out.add(clean.length() > MAX_LABEL ? clean.substring(0, MAX_LABEL) : clean);
            if (out.size() == MAX_QUESTIONS) break;
        }
        if (out.isEmpty()) out.add(DEFAULT_QUESTION);
        return out;
    }

    public static List<String> topics(List<String> configured) {
        List<String> out = new ArrayList<>();
        for (String t : configured) {
            String clean = t.trim().replace(':', ' ');
            if (clean.isEmpty()) continue;
            out.add(clean.length() > MAX_TOPIC ? clean.substring(0, MAX_TOPIC) : clean);
            if (out.size() == MAX_TOPICS) break;
        }
        if (out.isEmpty()) out.add(DEFAULT_TOPIC);
        return out;
    }

    /** One box of the form a ticket opens with. */
    public record Field(String label, boolean paragraph, boolean required, int max) { }

    /** A report about a player asks its own questions; every other topic asks the server's. */
    public static boolean isReport(String topic) {
        return topic != null && topic.toLowerCase(Locale.ROOT).contains("report");
    }

    public static List<Field> fields(String topic, List<String> configured) {
        if (isReport(topic)) {
            return List.of(new Field("Player name", false, true, 40), new Field("Why are you reporting them?", true, true, 1000),
                    new Field("Proof, such as a link (optional)", false, false, 300));
        }
        List<String> questions = questions(configured);
        List<Field> out = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) out.add(new Field(questions.get(i), i == 0, i == 0, i == 0 ? 1000 : 300));
        return out;
    }

    private static final Pattern LINK = Pattern.compile("https?://[^\\s<>()\\[\\]`|]+");

    /** A member's words, so that they cannot mention anyone or change the look of the message. Links stay links. */
    public static String escape(String text) {
        Matcher links = LINK.matcher(text);
        StringBuilder out = new StringBuilder();
        int from = 0;
        while (links.find()) {
            out.append(plain(text.substring(from, links.start()))).append(links.group());
            from = links.end();
        }
        return out.append(plain(text.substring(from))).toString();
    }

    private static String plain(String text) {
        // Quotes, headings and lists only work at the start of a line.
        return BridgeFormat.escapeMarkdown(text).replaceAll("(?m)^(\\s*)([>-])", "$1\\\\$2");
    }

    /** Questions and answers as one block of text, for the ticket's first message and its row. */
    public static String answers(List<String> questions, List<String> answers) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < questions.size(); i++) {
            String a = i < answers.size() && answers.get(i) != null && !answers.get(i).isBlank() ? escape(answers.get(i).trim()) : "-";
            sb.append("**").append(questions.get(i)).append("**\n").append(a).append("\n\n");
        }
        return sb.toString().trim();
    }

    /** One transcript line: {@code [2026-12-21 18:04] name: text (attachments)}. */
    public static String line(long epochSeconds, String author, String content, List<String> attachments) {
        StringBuilder sb = new StringBuilder("[").append(TIME.format(Instant.ofEpochSecond(epochSeconds))).append("] ")
                .append(author).append(": ").append(content == null ? "" : content);
        for (String url : attachments) sb.append(" [attachment: ").append(url).append(']');
        return sb.toString();
    }

    public static String header(long id, String guildName, String ownerName, String topic, long openedAt) {
        return "Ticket #" + id + " in " + guildName + "\nOpened by " + ownerName + " at "
                + TIME.format(Instant.ofEpochSecond(openedAt)) + " UTC\nTopic: " + topic + "\n----\n";
    }

    /** Ratings are 1 to 5 stars. */
    public static boolean validRating(int stars) {
        return stars >= 1 && stars <= 5;
    }
}
