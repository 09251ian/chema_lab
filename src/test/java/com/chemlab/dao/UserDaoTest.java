package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.model.Role;
import com.chemlab.model.User;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Self-registration against the live database; each account is removed afterwards. */
class UserDaoTest {

    private String username;

    @BeforeEach
    void setUp() {
        try {
            Database.testConnection();
        } catch (Exception e) {
            Assumptions.assumeTrue(false, "MySQL is not reachable; user test skipped.");
        }
        username = "signup" + System.nanoTime();
    }

    @Test
    void selfRegistrationCreatesAnActiveBorrowerAccount() throws SQLException {
        UserDao.register(username, "Self Signup Test", Role.STUDENT, "secret123");
        try {
            Optional<User> account = UserDao.authenticate(username, "secret123");
            assertTrue(account.isPresent());
            assertEquals(Role.STUDENT, account.get().role());
            assertEquals("Self Signup Test", account.get().fullName());
            assertTrue(account.get().active());

            // The same username cannot be registered twice.
            assertThrows(SQLException.class,
                    () -> UserDao.register(username, "Another Person", Role.INSTRUCTOR,
                            "secret123"));
        } finally {
            deleteAccount(username);
        }
    }

    @Test
    void selfRegistrationAcceptsInstructor() throws SQLException {
        UserDao.register(username, "Faculty Signup Test", Role.INSTRUCTOR, "secret123");
        try {
            Optional<User> account = UserDao.authenticate(username, "secret123");
            assertTrue(account.isPresent());
            assertEquals(Role.INSTRUCTOR, account.get().role());
        } finally {
            deleteAccount(username);
        }
    }

    @Test
    void selfRegistrationRefusesStaffAdminAndInvalidInput() throws SQLException {
        assertThrows(SQLException.class,
                () -> UserDao.register(username, "X", Role.ADMIN, "secret123"));
        assertThrows(SQLException.class,
                () -> UserDao.register(username, "X", Role.TECHNICIAN, "secret123"));
        assertThrows(SQLException.class,
                () -> UserDao.register(username, "X", null, "secret123"));
        assertThrows(SQLException.class,
                () -> UserDao.register("", "X", Role.STUDENT, "secret123"));
        assertThrows(SQLException.class,
                () -> UserDao.register(username, " ", Role.STUDENT, "secret123"));
        assertThrows(SQLException.class,
                () -> UserDao.register(username, "X", Role.STUDENT, "abc"));
        assertThrows(SQLException.class,
                () -> UserDao.register("bad name", "X", Role.STUDENT, "secret123"));
        assertThrows(SQLException.class,
                () -> UserDao.register("ab", "X", Role.STUDENT, "secret123"));

        assertFalse(accountExists(username));
    }

    private static boolean accountExists(String username) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM users WHERE username = ?")) {
            statement.setString(1, username);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1) > 0;
            }
        }
    }

    private static void deleteAccount(String username) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            int userId;
            try (PreparedStatement find = connection.prepareStatement(
                    "SELECT user_id FROM users WHERE username = ?")) {
                find.setString(1, username);
                try (ResultSet rows = find.executeQuery()) {
                    if (!rows.next()) {
                        return;
                    }
                    userId = rows.getInt(1);
                }
            }
            exec(connection, "DELETE FROM activity_logs WHERE user_id = ?", userId);
            exec(connection, "DELETE FROM notifications WHERE user_id = ?", userId);
            // The sign-up broadcasts a notification to staff, which belongs to them, not
            // to the new account; remove the test ones by their unique test names.
            execText(connection, "DELETE FROM notifications WHERE message LIKE ?",
                    "Self Signup Test%");
            execText(connection, "DELETE FROM notifications WHERE message LIKE ?",
                    "Faculty Signup Test%");
            exec(connection, "DELETE FROM users WHERE user_id = ?", userId);
        }
    }

    private static void exec(Connection connection, String sql, int id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            statement.executeUpdate();
        }
    }

    private static void execText(Connection connection, String sql, String value)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, value);
            statement.executeUpdate();
        }
    }
}
