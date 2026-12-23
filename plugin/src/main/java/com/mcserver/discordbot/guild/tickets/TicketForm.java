package com.mcserver.discordbot.guild.tickets;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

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

    /** Questions and answers as one block of text, for the ticket's first message and its row. */
    public static String answers(List<String> questions, List<String> answers) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < questions.size(); i++) {
            String a = i < answers.size() && answers.get(i) != null && !answers.get(i).isBlank() ? answers.get(i).trim() : "-";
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
