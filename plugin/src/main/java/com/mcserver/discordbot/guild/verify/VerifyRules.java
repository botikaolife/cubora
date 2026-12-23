package com.mcserver.discordbot.guild.verify;

import java.util.Random;

/** Pure rules for the verify button. */
public final class VerifyRules {

    public static final String ROLE = "verify.role-id";
    public static final String UNVERIFIED_ROLE = "verify.unverified-role-id";
    public static final String MIN_ACCOUNT_DAYS = "verify.min-account-days";
    public static final String REQUIRE_LINKED = "verify.require-linked";
    public static final String QUESTION = "verify.question";
    /** How long a question stays answerable. */
    public static final long QUESTION_SECONDS = 300;

    private VerifyRules() { }

    /** Why the member may not verify yet, or null if they may. */
    public static String refusal(long accountAgeDays, long minDays, boolean linked, boolean requireLinked, boolean alreadyVerified) {
        if (alreadyVerified) return "You are already verified.";
        if (accountAgeDays < minDays) {
            long wait = minDays - accountAgeDays;
            return "Your Discord account is too new to verify here. Please try again in " + wait + (wait == 1 ? " day." : " days.");
        }
        if (requireLinked && !linked) {
            return "This server asks you to link your Minecraft account first: run /link, then press Verify again.";
        }
        return null;
    }

    public record Question(String text, int answer) { }

    /** A small sum, enough to stop scripted joins pressing the button blindly. */
    public static Question question(Random random) {
        int a = 2 + random.nextInt(9);
        int b = 2 + random.nextInt(9);
        return new Question("What is " + a + " + " + b + "?", a + b);
    }

    /** True when the typed answer is the number expected (spaces ignored). */
    public static boolean correct(String typed, int answer) {
        if (typed == null) return false;
        try {
            return Integer.parseInt(typed.trim()) == answer;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
