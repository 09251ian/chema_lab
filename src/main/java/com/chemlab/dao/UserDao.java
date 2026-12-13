package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.model.Role;
import com.chemlab.model.User;
import com.chemlab.security.Authorization;
import com.chemlab.security.Passwords;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Module 1: user accounts, login and role checks. */
public final class UserDao {

    /** Consecutive failures allowed before the account is locked for a short time. */
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final int LOCK_MINUTES = 5;

    /**
     * Account types a person may choose on the public sign-up screen. Staff and
     * administrator accounts stay administrator-created, so approval and inventory
     * rights can never be self-granted.
     */
    private static final List<Role> SELF_SERVICE_ROLES =
            List.of(Role.STUDENT, Role.INSTRUCTOR);

    private UserDao() {
    }

    /**
     * Returns the account only when the username is active and the password matches.
     * Consecutive failures are counted on the row and lock the account briefly, so
     * the sign-in form cannot be used for unlimited guessing.
     */
    public static Optional<User> authenticate(String username, String password) throws SQLException {
        String sql = """
                SELECT user_id, username, password_hash, full_name, contact_number, id_number,
                       role, is_active, failed_login_attempts, locked_until
                FROM users
                WHERE username = ?
                """;
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username == null ? "" : username.trim());
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }
                int userId = rows.getInt("user_id");
                boolean active = rows.getBoolean("is_active");
                String storedHash = rows.getString("password_hash");
                int failures = rows.getInt("failed_login_attempts");
                Timestamp lockedUntil = rows.getTimestamp("locked_until");

                if (lockedUntil != null
                        && lockedUntil.toLocalDateTime().isAfter(LocalDateTime.now())) {
                    // SQLState 28000 marks an authorization failure, not a database outage.
                    throw new SQLException("Too many failed sign-in attempts. Try again after "
                            + lockedUntil.toLocalDateTime()
                                    .format(DateTimeFormatter.ofPattern("HH:mm")) + ".",
                            "28000");
                }
                if (!active || !Passwords.matches(password, storedHash)) {
                    recordFailure(connection, userId, failures);
                    return Optional.empty();
                }
                clearFailures(connection, userId);
                return Optional.of(new User(userId, rows.getString("username"),
                        rows.getString("full_name"), Role.valueOf(rows.getString("role")), true,
                        rows.getString("contact_number"), rows.getString("id_number")));
            }
        }
    }

    private static void recordFailure(Connection connection, int userId, int previousFailures)
            throws SQLException {
        int failures = previousFailures + 1;
        if (failures >= MAX_FAILED_ATTEMPTS) {
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE users
                    SET failed_login_attempts = ?,
                        locked_until = DATE_ADD(NOW(), INTERVAL ? MINUTE)
                    WHERE user_id = ?
                    """)) {
                statement.setInt(1, failures);
                statement.setInt(2, LOCK_MINUTES);
                statement.setInt(3, userId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, userId, "LOGIN_LOCKED", "USER", userId,
                    null, failures + " failed sign-in attempts");
        } else {
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE users SET failed_login_attempts = ? WHERE user_id = ?")) {
                statement.setInt(1, failures);
                statement.setInt(2, userId);
                statement.executeUpdate();
            }
        }
    }

    private static void clearFailures(Connection connection, int userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE users SET failed_login_attempts = 0, locked_until = NULL WHERE user_id = ?")) {
            statement.setInt(1, userId);
            statement.executeUpdate();
        }
    }

    /** The account types offered by the sign-up form; the DAO validates against this list. */
    public static List<Role> selfServiceRoles() {
        return SELF_SERVICE_ROLES;
    }

    /**
     * Creates an account from the public sign-up screen and records it in the audit
     * log. Only {@link #SELF_SERVICE_ROLES} are accepted, so the form cannot be used
     * to grant laboratory staff rights.
     */
    public static void register(String username, String fullName, Role role,
                                String plainPassword) throws SQLException {
        register(username, fullName, null, null, role, plainPassword);
    }

    public static void register(String username, String fullName, String contactNumber,
                                String idNumber, Role role, String plainPassword)
            throws SQLException {
        String cleanUsername = requireText(username, "Choose a username.");
        String cleanName = requireText(fullName, "Enter your full name.");
        String cleanContact = cleanOptional(contactNumber, 30, "Contact number");
        String cleanId = cleanOptional(idNumber, 50, "ID number");
        if (cleanUsername.length() < 3 || cleanUsername.length() > 50) {
            throw new SQLException("Username must be between 3 and 50 characters.");
        }
        if (cleanUsername.chars().anyMatch(Character::isWhitespace)) {
            throw new SQLException("Usernames cannot contain spaces.");
        }
        if (cleanName.length() > 100) {
            throw new SQLException("Full name must be 100 characters or fewer.");
        }
        if (role == null || !SELF_SERVICE_ROLES.contains(role)) {
            throw new SQLException("Choose a valid account type. Front Desk and"
                    + " SciLab Manager accounts are created by a SciLab Manager.");
        }
        validateNewPassword(plainPassword);

        Database.inTransaction(connection -> {
            int newId;
            String sql = """
                    INSERT INTO users (username, password_hash, full_name, contact_number,
                                       id_number, role)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """;
            try (PreparedStatement statement = connection.prepareStatement(
                    sql, Statement.RETURN_GENERATED_KEYS)) {
                statement.setString(1, cleanUsername);
                statement.setString(2, Passwords.hash(plainPassword));
                statement.setString(3, cleanName);
                statement.setString(4, cleanContact);
                statement.setString(5, cleanId);
                statement.setString(6, role.name());
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    keys.next();
                    newId = keys.getInt(1);
                }
            } catch (SQLIntegrityConstraintViolationException e) {
                throw new SQLException("The username \"" + cleanUsername
                        + "\" is already taken. Choose another one.", e);
            }
            ActivityLogDao.log(connection, newId, "SELF_REGISTER", "USER", newId,
                    null, cleanUsername + " (" + role.label() + ")");
            NotificationDao.notifyStaff(connection, "New account created",
                    cleanName + " signed up as " + role.label() + ".", "SYSTEM", null);
        });
    }

    /** Every account, including deactivated ones, so administrators can reactivate them. */
    public static List<User> listAll() throws SQLException {
        String sql = """
                SELECT user_id, username, full_name, contact_number, id_number, role, is_active
                FROM users
                ORDER BY role, full_name
                """;
        List<User> users = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                users.add(new User(
                        rows.getInt("user_id"),
                        rows.getString("username"),
                        rows.getString("full_name"),
                        Role.valueOf(rows.getString("role")),
                        rows.getBoolean("is_active"),
                        rows.getString("contact_number"),
                        rows.getString("id_number")));
            }
        }
        return users;
    }

    public static void create(String username, String fullName, Role role,
                              String plainPassword, Integer actorId) throws SQLException {
        create(username, fullName, null, null, role, plainPassword, actorId);
    }

    public static void create(String username, String fullName, String contactNumber,
                              String idNumber, Role role, String plainPassword,
                              Integer actorId) throws SQLException {
        String cleanUsername = requireText(username, "Enter a username.");
        String cleanName = requireText(fullName, "Enter the full name.");
        String cleanContact = cleanOptional(contactNumber, 30, "Contact number");
        String cleanId = cleanOptional(idNumber, 50, "ID number");
        if (role == null) {
            throw new SQLException("Select a role for the account.");
        }
        validateNewPassword(plainPassword);

        Database.inTransaction(connection -> {
            Role actorRole = Authorization.requireStaff(connection, actorId);
            if (actorRole == Role.TECHNICIAN
                    && (role != Role.STUDENT && role != Role.INSTRUCTOR)) {
                throw new SQLException("Front Desk accounts may only create student and faculty accounts.");
            }
            String sql = """
                    INSERT INTO users (username, password_hash, full_name, contact_number,
                                       id_number, role)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """;
            int newId;
            try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                statement.setString(1, cleanUsername);
                statement.setString(2, Passwords.hash(plainPassword));
                statement.setString(3, cleanName);
                statement.setString(4, cleanContact);
                statement.setString(5, cleanId);
                statement.setString(6, role.name());
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    keys.next();
                    newId = keys.getInt(1);
                }
            } catch (SQLIntegrityConstraintViolationException e) {
                throw new SQLException("The username \"" + cleanUsername + "\" is already taken.", e);
            }
            ActivityLogDao.log(connection, actorId, "CREATE_USER", "USER", newId,
                    null, cleanUsername + " (" + role.label() + ")");
        });
    }

    /**
     * Activates or deactivates an account. Refuses to deactivate the last active
     * administrator, which would leave nobody able to administer the system.
     */
    public static void setActive(int userId, boolean active, Integer actorId) throws SQLException {
        Database.inTransaction(connection -> {
            Authorization.requireAdmin(connection, actorId);
            String role;
            boolean currentlyActive;
            String username;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT username, role, is_active FROM users WHERE user_id = ? FOR UPDATE")) {
                statement.setInt(1, userId);
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        throw new SQLException("This account no longer exists.");
                    }
                    username = rows.getString("username");
                    role = rows.getString("role");
                    currentlyActive = rows.getBoolean("is_active");
                }
            }

            if (!active && currentlyActive && Role.ADMIN.name().equals(role)) {
                int others = countOtherActiveAdmins(connection, userId);
                if (others == 0) {
                    throw new SQLException("You cannot deactivate the last active SciLab Manager.");
                }
            }

            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE users SET is_active = ? WHERE user_id = ?")) {
                statement.setBoolean(1, active);
                statement.setInt(2, userId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, actorId,
                    active ? "ACTIVATE_USER" : "DEACTIVATE_USER", "USER", userId,
                    "active=" + currentlyActive, "active=" + active + " (" + username + ")");
        });
    }

    /** Sets a new password and records the change without ever logging the password. */
    public static void resetPassword(int userId, String plainPassword, Integer actorId)
            throws SQLException {
        validateNewPassword(plainPassword);
        Database.inTransaction(connection -> {
            Authorization.requireAdmin(connection, actorId);
            String username;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT username FROM users WHERE user_id = ? FOR UPDATE")) {
                statement.setInt(1, userId);
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        throw new SQLException("This account no longer exists.");
                    }
                    username = rows.getString("username");
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE users SET password_hash = ? WHERE user_id = ?")) {
                statement.setString(1, Passwords.hash(plainPassword));
                statement.setInt(2, userId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, actorId, "RESET_PASSWORD", "USER", userId,
                    null, "password reset for " + username);
        });
    }

    /**
     * Locks every administrator row before counting, so two administrators cannot
     * deactivate each other at the same moment and leave the system without one.
     */
    private static int countOtherActiveAdmins(Connection connection, int userId)
            throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement(
                "SELECT user_id FROM users WHERE role = 'ADMIN' AND is_active = TRUE FOR UPDATE")) {
            try (ResultSet ignored = lock.executeQuery()) {
                while (ignored.next()) {
                    // Reading the rows is what takes the locks.
                }
            }
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM users WHERE role = 'ADMIN' AND is_active = TRUE AND user_id <> ?")) {
            statement.setInt(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    private static void validateNewPassword(String plainPassword) throws SQLException {
        try {
            Passwords.requireAcceptable(plainPassword);
        } catch (IllegalArgumentException e) {
            throw new SQLException(e.getMessage(), e);
        }
    }

    /**
     * Permanently removes an account. Only an administrator may do this, and the
     * account must not be referenced by borrowing, return, damage or disposal
     * records (deactivate it instead in that case). The last active administrator
     * can never be removed, and nobody can remove their own account.
     */
    public static void delete(int userId, Integer actorId) throws SQLException {
        Database.inTransaction(connection -> {
            Authorization.requireAdmin(connection, actorId);
            String username;
            String role;
            boolean active;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT username, role, is_active FROM users WHERE user_id = ? FOR UPDATE")) {
                statement.setInt(1, userId);
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        throw new SQLException("This account no longer exists.");
                    }
                    username = rows.getString("username");
                    role = rows.getString("role");
                    active = rows.getBoolean("is_active");
                }
            }

            if (actorId != null && actorId == userId) {
                throw new SQLException("You cannot delete your own account.");
            }
            if (Role.ADMIN.name().equals(role) && active) {
                int others = countOtherActiveAdmins(connection, userId);
                if (others == 0) {
                    throw new SQLException("You cannot delete the last active SciLab Manager.");
                }
            }
            if (hasUserReferences(connection, userId)) {
                throw new SQLException("This account cannot be deleted because it is "
                        + "referenced by laboratory records. Deactivate it instead.");
            }

            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM notifications WHERE user_id = ?")) {
                statement.setInt(1, userId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM activity_logs WHERE user_id = ?")) {
                statement.setInt(1, userId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM users WHERE user_id = ?")) {
                statement.setInt(1, userId);
                if (statement.executeUpdate() != 1) {
                    throw new SQLException("This account no longer exists.");
                }
            }
            ActivityLogDao.log(connection, actorId, "DELETE_USER", "USER", userId,
                    "active=" + active, "deleted (" + username + ")");
        });
    }

    public static void delete(int userId, int actorId) throws SQLException {
        delete(userId, Integer.valueOf(actorId));
    }

    public static void deleteUser(int userId, Integer actorId) throws SQLException {
        delete(userId, actorId);
    }

    public static void deleteUser(int userId, int actorId) throws SQLException {
        delete(userId, Integer.valueOf(actorId));
    }

    public static void deleteAccount(int userId, Integer actorId) throws SQLException {
        delete(userId, actorId);
    }

    public static void deleteAccount(int userId, int actorId) throws SQLException {
        delete(userId, Integer.valueOf(actorId));
    }

    public static void remove(int userId, Integer actorId) throws SQLException {
        delete(userId, actorId);
    }

    public static void remove(int userId, int actorId) throws SQLException {
        delete(userId, Integer.valueOf(actorId));
    }

    public static void removeUser(int userId, Integer actorId) throws SQLException {
        delete(userId, actorId);
    }

    public static void removeUser(int userId, int actorId) throws SQLException {
        delete(userId, Integer.valueOf(actorId));
    }

    public static void removeAccount(int userId, Integer actorId) throws SQLException {
        delete(userId, actorId);
    }

    public static void removeAccount(int userId, int actorId) throws SQLException {
        delete(userId, Integer.valueOf(actorId));
    }

    public static void deleteById(int userId, Integer actorId) throws SQLException {
        delete(userId, actorId);
    }

    public static void deleteById(int userId, int actorId) throws SQLException {
        delete(userId, Integer.valueOf(actorId));
    }

    public static void delete(String username, Integer actorId) throws SQLException {
        Integer id = findUserIdByUsername(username);
        if (id == null) {
            throw new SQLException("This account no longer exists.");
        }
        delete(id.intValue(), actorId);
    }

    public static void delete(String username, int actorId) throws SQLException {
        delete(username, Integer.valueOf(actorId));
    }

    public static void deleteByUsername(String username, Integer actorId) throws SQLException {
        delete(username, actorId);
    }

    public static void deleteByUsername(String username, int actorId) throws SQLException {
        delete(username, Integer.valueOf(actorId));
    }

    public static void deleteAccount(String username, Integer actorId) throws SQLException {
        delete(username, actorId);
    }

    public static void deleteAccount(String username, int actorId) throws SQLException {
        delete(username, Integer.valueOf(actorId));
    }

    private static Integer findUserIdByUsername(String username) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT user_id FROM users WHERE username = ?")) {
            statement.setString(1, username == null ? "" : username.trim());
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return null;
                }
                return rows.getInt("user_id");
            }
        }
    }

    private static boolean hasUserReferences(Connection connection, int userId)
            throws SQLException {
        String[] checks = {
                "SELECT 1 FROM borrow_transactions "
                        + "WHERE borrower_id = ? OR reviewed_by = ? OR released_by = ? LIMIT 1",
                "SELECT 1 FROM returns WHERE processed_by = ? LIMIT 1",
                "SELECT 1 FROM damage_reports WHERE reported_by = ? LIMIT 1",
                "SELECT 1 FROM reagent_disposals WHERE disposed_by = ? LIMIT 1",
                "SELECT 1 FROM inventory_movements WHERE performed_by = ? LIMIT 1"
        };
        for (String sql : checks) {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                if (sql.contains("borrow_transactions")) {
                    statement.setInt(1, userId);
                    statement.setInt(2, userId);
                    statement.setInt(3, userId);
                } else {
                    statement.setInt(1, userId);
                }
                try (ResultSet rows = statement.executeQuery()) {
                    if (rows.next()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static String requireText(String value, String message) throws SQLException {
        if (value == null || value.isBlank()) {
            throw new SQLException(message);
        }
        return value.trim();
    }

    /** Trims an optional text field and enforces a maximum length. */
    private static String cleanOptional(String value, int maxLength, String label)
            throws SQLException {
        if (value == null || value.isBlank()) {
            return null;
        }
        String cleaned = value.trim();
        if (cleaned.length() > maxLength) {
            throw new SQLException(label + " must be " + maxLength
                    + " characters or fewer.");
        }
        return cleaned;
    }
}
