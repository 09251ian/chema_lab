package com.chemlab.security;

import org.mindrot.jbcrypt.BCrypt;

/** BCrypt password hashing, verification and the minimum password policy. */
public final class Passwords {

    /** Shortest password the system accepts, so a reset cannot weaken an account. */
    public static final int MIN_LENGTH = 6;

    private Passwords() {
    }

    /**
     * Hashes a new password.
     *
     * @throws IllegalArgumentException when the password is missing or too short
     */
    public static String hash(String plainPassword) {
        requireAcceptable(plainPassword);
        return BCrypt.hashpw(plainPassword, BCrypt.gensalt(10));
    }

    /** Rejects a missing or too-short new password before it reaches the database. */
    public static void requireAcceptable(String plainPassword) {
        if (plainPassword == null) {
            throw new IllegalArgumentException("Enter a password.");
        }
        if (plainPassword.length() < MIN_LENGTH) {
            throw new IllegalArgumentException(
                    "Password must be at least " + MIN_LENGTH + " characters.");
        }
    }

    public static boolean matches(String plainPassword, String storedHash) {
        if (plainPassword == null || storedHash == null || storedHash.isBlank()) {
            return false;
        }
        try {
            return BCrypt.checkpw(plainPassword, storedHash);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
