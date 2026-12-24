package com.mcserver.discordbot.game.login;

import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Codes that let one name choose a new password. Each works once, for an hour, and is only in memory. */
final class Codes {

    static final long SECONDS = 3600;
    /** Without the letters and digits that look alike. */
    private static final String SIGNS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 6;

    private record Code(String text, long until) { }

    private final Map<String, Code> codes = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    String make(String key, long now) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < LENGTH; i++) text.append(SIGNS.charAt(random.nextInt(SIGNS.length())));
        codes.put(key, new Code(text.toString(), now + SECONDS));
        return text.toString();
    }

    boolean waits(String key, long now) {
        Code c = codes.get(key);
        return c != null && c.until() > now;
    }

    boolean matches(String key, String typed, long now) {
        return waits(key, now) && codes.get(key).text().equalsIgnoreCase(typed.strip());
    }

    void used(String key) {
        codes.remove(key);
    }
}
