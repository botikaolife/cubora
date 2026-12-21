package com.mcserver.discordbot.db;

/** Unchecked wrapper for SQL failures so store APIs stay free of {@code throws SQLException}. */
public class DatabaseException extends RuntimeException {
    public DatabaseException(String message, Throwable cause) {
        super(message, cause);
    }
}
