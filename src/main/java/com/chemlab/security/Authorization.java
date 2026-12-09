package com.chemlab.security;

import com.chemlab.model.Role;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Authorization helpers that run inside the caller's transaction, so a permission
 * can never be granted by hiding a button. Every mutating DAO method calls one of
 * these before it touches data.
 */
public final class Authorization {

    private Authorization() {
    }

    /** The role of an active account, or a readable failure when it cannot act. */
    public static Role roleOf(Connection connection, Integer userId) throws SQLException {
        if (userId == null) {
            throw new SQLException("You must be signed in to perform this action.");
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT role, is_active FROM users WHERE user_id = ?")) {
            statement.setInt(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("The signed-in account no longer exists.");
                }
                if (!rows.getBoolean("is_active")) {
                    throw new SQLException("This account has been deactivated.");
                }
                return Role.valueOf(rows.getString("role"));
            }
        }
    }

    /** Administrators and laboratory technicians only. */
    public static Role requireStaff(Connection connection, Integer userId) throws SQLException {
        Role role = roleOf(connection, userId);
        if (!role.isStaff()) {
            throw new SQLException("Only laboratory staff can perform this action.");
        }
        return role;
    }

    /** Student or faculty/teacher accounts only: laboratory staff may not borrow. */
    public static Role requireBorrower(Connection connection, Integer userId) throws SQLException {
        Role role = roleOf(connection, userId);
        if (role.isStaff()) {
            throw new SQLException("Only student and faculty accounts can submit borrowing requests.");
        }
        return role;
    }

    /** Administrators only. */
    public static Role requireAdmin(Connection connection, Integer userId) throws SQLException {
        Role role = roleOf(connection, userId);
        if (role != Role.ADMIN) {
            throw new SQLException("Only an administrator can perform this action.");
        }
        return role;
    }
}
