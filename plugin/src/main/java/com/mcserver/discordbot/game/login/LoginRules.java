package com.mcserver.discordbot.game.login;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Names, accounts, password rules and what must not reach the console. Pure. */
final class LoginRules {

    static final int MAX_LENGTH = 100;
    private static final Pattern COMMAND_LINE = Pattern.compile("^(\\S+) issued server command: /(?:[^\\s:]+:)?(\\S*)");

    /** Someone this server has heard of. */
    record Known(UUID uuid, String name) { }

    private LoginRules() { }

    static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /** The account Minecraft makes up for a name when it does not check accounts. */
    static UUID offlineId(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Who a name was on this server before, best guess first in {@code known}. A real account wins over a made-up one, so
     * items, homes and operator rights from the time when accounts were checked stay with the name. Null for a new name.
     */
    static Known before(String name, Collection<Known> known) {
        Known found = null;
        for (Known one : known) {
            if (!one.name().equalsIgnoreCase(name)) continue;
            if (one.uuid().version() == 4) return one;
            if (found == null) found = one;
        }
        return found;
    }

    /** What is wrong with a new password, or null. */
    static String problem(String password, String name, int min) {
        if (password.length() < min) return "Too short. Use at least " + min + " characters.";
        if (password.length() > MAX_LENGTH) return "Too long. Use at most " + MAX_LENGTH + " characters.";
        if (password.equalsIgnoreCase(name)) return "Your name is too easy to guess. Choose something else.";
        if (password.chars().distinct().count() < 3) return "Too easy to guess. Choose something else.";
        return null;
    }

    /** What someone typed after /login or /register, where other servers want a new password twice. */
    static String typed(String line) {
        String[] parts = line.strip().split("\\s+", 2);
        if (parts.length < 2) return "";
        String text = parts[1].strip();
        int half = text.length() / 2;
        boolean twice = text.length() % 2 == 1 && text.charAt(half) == ' ' && text.substring(0, half).equals(text.substring(half + 1));
        return twice ? text.substring(0, half) : text;
    }

    static boolean isLoginCommand(String line) {
        return isLogin(command(line));
    }

    static boolean isRegister(String line) {
        return command(line).equals("register");
    }

    private static String command(String line) {
        String name = line.strip().split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        name = name.substring(name.lastIndexOf(':') + 1);
        return name.startsWith("/") ? name.substring(1) : name;
    }

    private static boolean isLogin(String command) {
        return command.equals("login") || command.equals("register");
    }

    /** Whether a line of the console may have a password in it: these commands, and anything typed by who is not logged in. */
    static boolean secret(String consoleLine, java.util.function.Predicate<String> waiting) {
        Matcher m = COMMAND_LINE.matcher(consoleLine);
        if (!m.find()) return false;
        String command = m.group(2).toLowerCase(Locale.ROOT);
        return isLogin(command) || command.equals("password") || waiting.test(m.group(1));
    }
}
