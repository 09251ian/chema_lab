package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.model.Notification;
import com.chemlab.model.Role;
import com.chemlab.security.Authorization;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** Persistent in-app notifications. No email is sent. */
public final class NotificationDao {

    private static final int LIST_LIMIT = 200;

    private NotificationDao() {
    }

    /** Writes one notification on the caller's connection, inside its transaction. */
    public static void create(Connection connection, int userId, String title, String message,
                              String category, Integer transactionId) throws SQLException {
        String sql = """
                INSERT INTO notifications (user_id, title, message, category, transaction_id)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            statement.setString(2, title);
            statement.setString(3, message.length() > 500 ? message.substring(0, 500) : message);
            statement.setString(4, category);
            if (transactionId == null) {
                statement.setNull(5, Types.INTEGER);
            } else {
                statement.setInt(5, transactionId);
            }
            statement.executeUpdate();
        }
    }

    /** Sends the same notification to every active administrator and technician. */
    public static void notifyStaff(Connection connection, String title, String message,
                                   String category, Integer transactionId) throws SQLException {
        List<Integer> staff = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT user_id FROM users
                WHERE is_active = TRUE AND role IN ('ADMIN', 'TECHNICIAN')
                """)) {
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    staff.add(rows.getInt("user_id"));
                }
            }
        }
        for (int userId : staff) {
            create(connection, userId, title, message, category, transactionId);
        }
    }

    public static List<Notification> list(int userId, boolean unreadOnly) throws SQLException {
        return list(userId, unreadOnly, false);
    }

    public static List<Notification> list(int userId, boolean unreadOnly, boolean includeArchived)
            throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT notification_id, title, message, category, transaction_id,
                       is_read, created_at
                FROM notifications
                WHERE user_id = ?
                """);
        if (!includeArchived) {
            sql.append(" AND COALESCE(is_deleted, FALSE) = FALSE"
                    + " AND COALESCE(is_archived, FALSE) = FALSE");
        } else {
            sql.append(" AND COALESCE(is_archived, FALSE) = TRUE");
        }
        if (unreadOnly) {
            sql.append(" AND is_read = FALSE");
        }
        sql.append(" ORDER BY created_at DESC, notification_id DESC LIMIT ").append(LIST_LIMIT);
        String finalSql = sql.toString();
        List<Notification> notifications = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(finalSql)) {
            statement.setInt(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    Integer transactionId = rows.getObject("transaction_id") == null
                            ? null : rows.getInt("transaction_id");
                    notifications.add(new Notification(
                            rows.getInt("notification_id"),
                            rows.getString("title"),
                            rows.getString("message"),
                            rows.getString("category"),
                            transactionId,
                            rows.getBoolean("is_read"),
                            rows.getTimestamp("created_at").toLocalDateTime()));
                }
            }
        }
        return notifications;
    }

    public static int unreadCount(int userId) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND is_read = FALSE"
                             + " AND COALESCE(is_deleted, FALSE) = FALSE"
                             + " AND COALESCE(is_archived, FALSE) = FALSE")) {
            statement.setInt(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getInt(1) : 0;
            }
        }
    }

    /** Archives (soft-deletes) or restores a notification owned by the user. */
    public static void setArchived(int notificationId, boolean archived, int actorId)
            throws SQLException {
        archive(notificationId, archived, actorId);
    }

    public static void archive(int notificationId, boolean archived, int actorId)
            throws SQLException {
        softDelete(notificationId, archived, actorId);
    }

    public static void restore(int notificationId, int actorId) throws SQLException {
        softDelete(notificationId, false, actorId);
    }

    public static void softDelete(int notificationId, boolean archived, int actorId)
            throws SQLException {
        Database.inTransaction(connection -> {
            Authorization.roleOf(connection, actorId);
            int owner;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT user_id FROM notifications WHERE notification_id = ? FOR UPDATE")) {
                statement.setInt(1, notificationId);
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        throw new SQLException("That notification no longer exists.");
                    }
                    owner = rows.getInt("user_id");
                }
            }
            if (owner != actorId) {
                throw new SQLException("You can only manage your own notifications.");
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE notifications
                    SET is_deleted = ?, is_archived = ?,
                        deleted_at = ?, deleted_by = ?
                    WHERE notification_id = ? AND user_id = ?
                    """)) {
                statement.setBoolean(1, archived);
                statement.setBoolean(2, archived);
                if (archived) {
                    statement.setTimestamp(3, new java.sql.Timestamp(System.currentTimeMillis()));
                    statement.setInt(4, actorId);
                } else {
                    statement.setNull(3, java.sql.Types.TIMESTAMP);
                    statement.setNull(4, java.sql.Types.INTEGER);
                }
                statement.setInt(5, notificationId);
                statement.setInt(6, actorId);
                if (statement.executeUpdate() != 1) {
                    throw new SQLException("That notification no longer exists.");
                }
            }
            ActivityLogDao.log(connection, actorId,
                    archived ? "ARCHIVE_NOTIFICATION" : "RESTORE_NOTIFICATION",
                    "NOTIFICATION", notificationId, null, "notification_id=" + notificationId);
        });
    }

    /** Marks one notification read; only its owner can do it. */
    public static void markRead(int notificationId, int userId) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE notifications SET is_read = TRUE
                     WHERE notification_id = ? AND user_id = ?
                     """)) {
            statement.setInt(1, notificationId);
            statement.setInt(2, userId);
            if (statement.executeUpdate() == 0) {
                throw new SQLException("That notification no longer exists.");
            }
        }
    }

    public static int markAllRead(int userId) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE notifications SET is_read = TRUE WHERE user_id = ? AND is_read = FALSE")) {
            statement.setInt(1, userId);
            return statement.executeUpdate();
        }
    }

    /**
     * Raises the stock alerts staff must act on. At most one alert per title per day
     * is stored, so opening the screen repeatedly cannot flood the list.
     */
    public static void syncInventoryAlerts(int userId) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            Role role = Authorization.roleOf(connection, userId);
            if (!role.isStaff()) {
                return;
            }
            int lowStock = count(connection, """
                    SELECT COUNT(*) FROM reagents
                    WHERE is_archived = FALSE AND is_contaminated = FALSE
                      AND quantity_available > 0
                      AND (expiration_date IS NULL OR expiration_date >= CURDATE())
                      AND quantity_available < min_stock_level
                    """);
            if (lowStock > 0) {
                alertIfStale(connection, userId, "Low stock reagents",
                        lowStock + " reagent(s) are below their minimum stock level.", "INVENTORY");
            }
            int expired = count(connection, """
                    SELECT COUNT(*) FROM reagents
                    WHERE is_archived = FALSE AND expiration_date IS NOT NULL
                      AND expiration_date < CURDATE()
                    """);
            if (expired > 0) {
                alertIfStale(connection, userId, "Expired reagents",
                        expired + " reagent(s) have expired and must not be dispensed.", "INVENTORY");
            }
            int expiring = count(connection, """
                    SELECT COUNT(*) FROM reagents
                    WHERE is_archived = FALSE AND expiration_date IS NOT NULL
                      AND expiration_date >= CURDATE()
                      AND expiration_date <= DATE_ADD(CURDATE(), INTERVAL 30 DAY)
                    """);
            if (expiring > 0) {
                alertIfStale(connection, userId, "Reagents expiring soon",
                        expiring + " reagent(s) expire within 30 days.", "INVENTORY");
            }
        }
    }

    public static void syncOverdueAlerts() throws SQLException {
        syncOverdueNotifications();
    }

    public static void syncOverdueAlerts(int userId) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            com.chemlab.model.Role role = Authorization.roleOf(connection, userId);
            if (role.isStaff()) {
                syncOverdueNotifications();
            } else {
                syncOverdueNotifications(userId);
            }
        }
    }

    /** Generates daily overdue notifications for every overdue borrowing. */
    public static void syncOverdueNotifications() throws SQLException {
        syncOverdueNotifications(null);
    }

    public static void syncOverdueNotifications(int userId) throws SQLException {
        syncOverdueNotifications(Integer.valueOf(userId));
    }

    private static void syncOverdueNotifications(Integer borrowerId) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            StringBuilder sql = new StringBuilder("""
                    SELECT t.transaction_id, t.transaction_no, t.borrower_id,
                           t.expected_return_date
                    FROM borrow_transactions t
                    WHERE t.status IN ('BORROWED', 'PARTIALLY_RETURNED')
                      AND t.expected_return_date IS NOT NULL
                      AND t.expected_return_date <= CURDATE()
                      AND COALESCE(t.is_deleted, FALSE) = FALSE
                      AND COALESCE(t.is_archived, FALSE) = FALSE
                    """);
            if (borrowerId != null) {
                sql.append(" AND t.borrower_id = ?");
            }
            sql.append(" ORDER BY t.transaction_id");
            try (PreparedStatement statement = connection.prepareStatement(sql.toString())) {
                if (borrowerId != null) {
                    statement.setInt(1, borrowerId);
                }
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        int transactionId = rows.getInt("transaction_id");
                        String number = rows.getString("transaction_no");
                        int borrower = rows.getInt("borrower_id");
                        LocalDate due = rows.getDate("expected_return_date").toLocalDate();
                        long days = ChronoUnit.DAYS.between(due, LocalDate.now());
                        if (days < 0) {
                            days = 0;
                        }
                        String items = apparatusNames(connection, transactionId);
                        String message = number + " (transaction ID " + transactionId
                                + ") is overdue. Borrowed item(s): " + items
                                + ". Due date: " + due
                                + ". Overdue by " + days + " day(s). Please return the items.";
                        alertIfStale(connection, borrower, "Overdue borrowing", message,
                                "OVERDUE", transactionId);
                    }
                }
            }
        }
    }

    private static String apparatusNames(Connection connection, int transactionId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COALESCE(GROUP_CONCAT(DISTINCT a.name SEPARATOR ', '),
                                'Borrowed apparatus')
                FROM transaction_details d
                LEFT JOIN apparatus_items a ON a.item_id = d.apparatus_item_id
                WHERE d.transaction_id = ? AND d.item_type = 'APPARATUS'
                """)) {
            statement.setInt(1, transactionId);
            try (ResultSet rows = statement.executeQuery()) {
                String names = rows.next() ? rows.getString(1) : null;
                return names == null || names.isBlank() ? "Borrowed apparatus" : names;
            }
        }
    }

    private static void alertIfStale(Connection connection, int userId, String title,
                                     String message, String category) throws SQLException {
        alertIfStale(connection, userId, title, message, category, null);
    }

    private static void alertIfStale(Connection connection, int userId, String title,
                                     String message, String category, Integer transactionId)
            throws SQLException {
        int recent;
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COUNT(*) FROM notifications
                WHERE user_id = ? AND title = ?
                  AND ((? IS NULL AND transaction_id IS NULL) OR transaction_id = ?)
                  AND DATE(created_at) >= CURDATE()
                """)) {
            statement.setInt(1, userId);
            statement.setString(2, title);
            if (transactionId == null) {
                statement.setNull(3, java.sql.Types.INTEGER);
                statement.setNull(4, java.sql.Types.INTEGER);
            } else {
                statement.setInt(3, transactionId);
                statement.setInt(4, transactionId);
            }
            try (ResultSet rows = statement.executeQuery()) {
                recent = rows.next() ? rows.getInt(1) : 0;
            }
        }
        if (recent == 0) {
            create(connection, userId, title, message, category, transactionId);
        }
    }

    private static int count(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            return rows.next() ? rows.getInt(1) : 0;
        }
    }
}
