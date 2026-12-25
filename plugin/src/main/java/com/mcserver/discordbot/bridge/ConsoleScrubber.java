package com.mcserver.discordbot.bridge;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Takes out of a console line what must not be read on Discord: network addresses, passwords, login and link codes,
 * tokens, and the words of private messages. Pure. When in doubt it takes out too much.
 */
public final class ConsoleScrubber {

    static final String HIDDEN = "***";
    static final String IP = "<ip>";

    /** Colours and other terminal codes. */
    private static final Pattern CODES = Pattern.compile("\u001B\\[[0-9;?]*[ -/]*[@-~]|\u00a7.");
    /** A command whose words are secret, wherever in the line it stands. Everything after it goes. */
    private static final Pattern SECRET_COMMAND = Pattern.compile("(?i)(?<![\\w/.])(/(?:[a-z0-9_.-]+:)?"
            + "(?:login|log|l|register|reg|changepassword|changepass|cp|password|passwd|unregister|unreg|premium|2fa|totp|authme|auth|link|unlink|verify|captcha))"
            + "(?![\\w/-])[ \\t]+\\S[^\\r\\n]*");
    private static final Pattern MESSAGE_COMMAND = Pattern.compile("(?i)(?<![\\w/.])(/(?:[a-z0-9_.-]+:)?(?:msg|tell|w|whisper|pm|dm|m|t)[ \\t]+\\S+)[ \\t]+\\S[^\\r\\n]*");
    private static final Pattern REPLY_COMMAND = Pattern.compile("(?i)(?<![\\w/.])(/(?:[a-z0-9_.-]+:)?(?:r|reply|mail))[ \\t]+\\S[^\\r\\n]*");
    /** "code is 123456", "password: hunter2", "token=abc". */
    private static final Pattern NAMED = Pattern.compile("(?i)\\b((?:link |login |pairing |claim |verification )?(?:code|password|passcode|pass|pin|token|secret|api[-_ ]?key)"
            + "(?:[ \\t]*[:=][ \\t]*|[ \\t]+is[ \\t]+))(\"[^\"\\r\\n]*\"|\\S+)");
    /** "Your link code 123456": a code said without a sign in between. */
    private static final Pattern CODE_NUMBER = Pattern.compile("(?i)\\b(code[ \\t]+)(?=[A-Z0-9-]*\\d)[A-Z0-9-]{4,}\\b");
    private static final List<Pattern> TOKENS = List.of(
            // Discord bot tokens and webhooks, bearer tokens, Google, GitHub and the claim links of playit.
            Pattern.compile("\\b[\\w-]{23,32}\\.[\\w-]{6,7}\\.[\\w-]{27,}"),
            Pattern.compile("(?i)(?<=/api/webhooks/)\\d+/[\\w-]+"),
            Pattern.compile("(?i)(?<=\\bBearer )\\S+"),
            Pattern.compile("\\bya29\\.[\\w-]+|\\bgh[pousr]_\\w{20,}"),
            Pattern.compile("(?i)(?<=playit\\.gg/claim/)[\\w-]+"),
            Pattern.compile("\\b[0-9a-fA-F]{40,}\\b"));

    private static final String BYTE = "(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)";
    private static final String V4 = "(?:" + BYTE + "\\.){3}" + BYTE;
    private static final Pattern IPV4 = Pattern.compile("(?<![\\d.])" + V4 + "(?!\\.?\\d)(?::\\d{1,5})?");
    /** Anything that could be IPv6; {@link #isV6} decides. */
    private static final Pattern MAYBE_V6 = Pattern.compile("(?<![\\w:.])(?=[0-9A-Fa-f]*:[0-9A-Fa-f]*:)[0-9A-Fa-f:]{2,45}(?:(?<=:)" + V4
            + "|(?:\\.\\d{1,3}){3})?(?:%[\\w.]+)?(?![\\w])");

    private ConsoleScrubber() { }

    /** @param known secrets of this server, such as the bot token, taken out wherever they stand */
    public static String scrub(String line, List<String> known) {
        String out = CODES.matcher(line).replaceAll("");
        for (String secret : known) if (secret != null && secret.length() >= 8) out = out.replace(secret, HIDDEN);
        out = SECRET_COMMAND.matcher(out).replaceAll("$1 " + HIDDEN);
        out = MESSAGE_COMMAND.matcher(out).replaceAll("$1 " + HIDDEN);
        out = REPLY_COMMAND.matcher(out).replaceAll("$1 " + HIDDEN);
        for (Pattern token : TOKENS) out = token.matcher(out).replaceAll(HIDDEN);
        out = NAMED.matcher(out).replaceAll("$1" + HIDDEN);
        out = CODE_NUMBER.matcher(out).replaceAll("$1" + HIDDEN);
        out = MAYBE_V6.matcher(out).replaceAll(found -> Matcher.quoteReplacement(isV6(found.group()) ? IP : found.group()));
        return IPV4.matcher(out).replaceAll(IP);
    }

    private static boolean isV6(String text) {
        String address = text.replaceAll("%.*", "");
        int groups = 8;
        int v4 = address.indexOf('.');
        if (v4 >= 0) {
            int colon = address.lastIndexOf(':', v4);
            if (colon < 0) return false;
            address = address.substring(0, colon + 1) + "0:0";
        }
        int gap = address.indexOf("::");
        if (gap != address.lastIndexOf("::") || address.contains(":::")) return false;
        if (gap < 0) return address.split(":", -1).length == groups && sized(address);
        if (!address.matches(".*[0-9A-Fa-f].*")) return false;
        int used = 0;
        for (String part : address.split(":")) if (!part.isEmpty()) used++;
        return used < groups && sized(address) && !(address.startsWith(":") && gap != 0) && !(address.endsWith(":") && gap != address.length() - 2);
    }

    private static boolean sized(String address) {
        for (String part : address.split(":", -1)) if (part.length() > 4) return false;
        return !(address.startsWith(":") && !address.startsWith("::")) && !(address.endsWith(":") && !address.endsWith("::"));
    }
}
