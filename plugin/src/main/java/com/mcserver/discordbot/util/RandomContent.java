package com.mcserver.discordbot.util;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Curated static content for !joke, !quote and !meme.
 *
 * Deliberately not calling a live joke/meme/quote API: this plugin already
 * shares the server's JVM and heap with the game, and a
 * third-party HTTP call on every command run adds an external failure point
 * (timeouts, downtime, rate limits) for very little payoff. A short curated
 * list is instant, always available, and has zero extra dependencies. Easy
 * to swap for a live API later if the community outgrows these lists -
 * just replace the body of the three getters below.
 */
public class RandomContent {

    private static final List<String> JOKES = List.of(
            "Why do programmers prefer dark mode? Because light attracts bugs.",
            "I told my computer I needed a break, and it said no problem — it needed one too.",
            "Why do Java developers wear glasses? Because they don't C#.",
            "A SQL query walks into a bar, walks up to two tables and asks: 'Can I join you?'",
            "There are 10 types of people in the world: those who understand binary, and those who don't.",
            "Why did the Minecraft creeper break up with his girlfriend? She kept blowing up at him.",
            "How many programmers does it take to change a light bulb? None — that's a hardware problem.",
            "Why was the JavaScript developer sad? Because they didn't Node how to Express their feelings.",
            "I'd tell you a UDP joke, but you might not get it.",
            "Why do redstone engineers never get lost? They always follow the circuit."
    );

    private static final List<String> QUOTES = List.of(
            "\"The only way to do great work is to love what you do.\" — Steve Jobs",
            "\"It always seems impossible until it's done.\" — Nelson Mandela",
            "\"Simplicity is the soul of efficiency.\" — Austin Freeman",
            "\"First, solve the problem. Then, write the code.\" — John Johnson",
            "\"Success is not final, failure is not fatal: it is the courage to continue that counts.\" — Winston Churchill",
            "\"The best error message is the one that never shows up.\" — Thomas Fuchs",
            "\"Don't watch the clock; do what it does. Keep going.\" — Sam Levenson",
            "\"Whether you think you can or you think you can't, you're right.\" — Henry Ford"
    );

    // Text-based "memes" (caption style) rather than hotlinked images - no external
    // URLs to fabricate or go stale/dead, no risk of linking to unvetted content.
    private static final List<String> MEMES = List.of(
            "Nobody:\nAbsolutely nobody:\nThe Discord bot at 3am: *pings @here for a coin flip result*",
            "Me: I'll just check the server for five minutes.\nAlso me, six hours later: still mining.",
            "When you finally break a diamond block with a wooden pickaxe you forgot to check:\n💀",
            "Server staff: don't grief.\nAlso server staff: *accidentally deletes their own base with /clear*",
            "That feeling when you place TNT to mine faster and remember you didn't bring flint and steel."
    );

    public static String randomJoke() {
        return JOKES.get(ThreadLocalRandom.current().nextInt(JOKES.size()));
    }

    public static String randomQuote() {
        return QUOTES.get(ThreadLocalRandom.current().nextInt(QUOTES.size()));
    }

    public static String randomMeme() {
        return MEMES.get(ThreadLocalRandom.current().nextInt(MEMES.size()));
    }
}
