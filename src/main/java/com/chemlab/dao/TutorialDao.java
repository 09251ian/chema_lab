package com.chemlab.dao;

import com.chemlab.db.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Tracks one-time tutorial completion per borrower account. */
public final class TutorialDao {

    public static final String BORROWER_TUTORIAL = "borrower:first-login";

    private TutorialDao() {
    }

    public static boolean isCompleted(int userId, String featureKey) throws SQLException {
        String sql = "SELECT 1 FROM tutorial_completions WHERE user_id = ? AND feature_key = ?";
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            statement.setString(2, featureKey);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    public static void markCompleted(int userId, String featureKey) throws SQLException {
        String sql = "INSERT IGNORE INTO tutorial_completions (user_id, feature_key) VALUES (?, ?)";
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            statement.setString(2, featureKey);
            statement.executeUpdate();
        }
    }
}
