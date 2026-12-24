package com.mcserver.discordbot.game.login;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Base64;

/**
 * Turns a password into a text that lets it be checked but not read back. Slow on purpose, so that trying many passwords
 * against a copied database takes long. Pure; call it away from the main thread.
 */
final class PasswordHash {

    /** What OWASP advises for PBKDF2 with SHA-256. Kept in each hash, so it can be raised later. */
    static final int ROUNDS = 600_000;
    private static final String KIND = "pbkdf2-sha256";
    private static final int SALT_BYTES = 16;
    private static final int HASH_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordHash() { }

    static String make(String password) {
        return make(password, ROUNDS);
    }

    static String make(String password, int rounds) {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        Base64.Encoder text = Base64.getEncoder().withoutPadding();
        return KIND + "$" + rounds + "$" + text.encodeToString(salt) + "$" + text.encodeToString(derive(password, salt, rounds));
    }

    /** False also for a hash that can't be read. */
    static boolean matches(String password, String hash) {
        String[] parts = hash.split("\\$");
        if (parts.length != 4 || !parts[0].equals(KIND)) return false;
        try {
            byte[] wanted = Base64.getDecoder().decode(parts[3]);
            return MessageDigest.isEqual(wanted, derive(password, Base64.getDecoder().decode(parts[2]), Integer.parseInt(parts[1])));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] derive(String password, byte[] salt, int rounds) {
        // The same letters can be typed as different characters, depending on the keyboard.
        PBEKeySpec spec = new PBEKeySpec(Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray(), salt, rounds, HASH_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("This Java can't make password hashes", e);
        } finally {
            spec.clearPassword();
        }
    }
}
