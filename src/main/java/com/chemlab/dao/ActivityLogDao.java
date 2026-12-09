package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.model.ActivityEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/** Module 10: records important inventory and transaction changes. */
public final class ActivityLogDao {

    private ActivityLogDao() {
    }

    /** Newest log entries with the acting user's name, for the dashboard feed. */
    public static List<ActivityEntry> recent(int limit) throws SQLException {
        String sql = """
                SELECT l.action, l.entity_type, l.entity_id, l.created_at,
                       COALESCE(u.full_name, 'System') AS actor
                FROM activity_logs l
                LEFT JOIN users u ON u.user_id = l.user_id
                ORDER BY l.created_at DESC, l.log_id DESC
                LIMIT ?
                """;
        List<ActivityEntry> entries = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, limit);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    Integer entityId = rows.getObject("entity_id") == null
                            ? null : rows.getInt("entity_id");
                    entries.add(new ActivityEntry(
                            rows.getString("action"),
                            rows.getString("entity_type"),
                            entityId,
                            rows.getString("actor"),
                            rows.getTimestamp("created_at").toLocalDateTime()));
                }
            }
        }
        return entries;
    }

    /** Writes one log row on the caller's connection, inside the same transaction. */
    public static void log(Connection connection, Integer userId, String action,
                           String entityType, Integer entityId,
                           String oldValue, String newValue) throws SQLException {
        String sql = """
                INSERT INTO activity_logs
                    (user_id, action, entity_type, entity_id, old_value, new_value)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            if (userId == null) {
                statement.setNull(1, Types.INTEGER);
            } else {
                statement.setInt(1, userId);
            }
            statement.setString(2, action);
            statement.setString(3, entityType);
            if (entityId == null) {
                statement.setNull(4, Types.INTEGER);
            } else {
                statement.setInt(4, entityId);
            }
            statement.setString(5, oldValue);
            statement.setString(6, newValue);
            statement.executeUpdate();
        }
    }
}
