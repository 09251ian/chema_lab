package com.chemlab.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordsTest {

    @Test
    void hashVerifiesOnlyTheOriginalPassword() {
        String hash = Passwords.hash("student123");
        assertTrue(Passwords.matches("student123", hash));
        assertFalse(Passwords.matches("student124", hash));
    }

    @Test
    void hashIsSaltedSoTwoHashesDiffer() {
        String first = Passwords.hash("admin123");
        String second = Passwords.hash("admin123");
        assertFalse(first.equals(second));
        assertTrue(Passwords.matches("admin123", first));
        assertTrue(Passwords.matches("admin123", second));
    }

    @Test
    void shortPasswordIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> Passwords.hash("abc"));
    }

    @Test
    void missingPasswordIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> Passwords.hash(null));
    }

    @Test
    void blankStoredHashNeverMatches() {
        assertFalse(Passwords.matches("anything", "  "));
        assertFalse(Passwords.matches("anything", null));
    }

    @Test
    void malformedStoredHashNeverMatches() {
        assertFalse(Passwords.matches("anything", "not-a-bcrypt-hash"));
    }
}
