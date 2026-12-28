package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.model.ApparatusCondition;
import com.chemlab.model.ApparatusItem;
import com.chemlab.model.BorrowStatus;
import com.chemlab.model.CartLine;
import com.chemlab.model.Notification;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotificationFlowTest {

    private static final int ADMIN_ID = 1;
    private static final int TECHNICIAN_ID = 2;
    private static final int BORROWER_ID = 334;
    private static final String SUFFIX = String.valueOf(System.nanoTime());

    private int apparatusId;
    private int transactionId;
    private final List<Integer> apparatusIds = new ArrayList<>();
    private final List<Integer> transactionIds = new ArrayList<>();
    private final List<Integer> notificationIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        Assumptions.assumeTrue(databaseAvailable(), "MySQL is not reachable");
        try {
            ApparatusDao.create(new ApparatusItem(0, "Notif Beaker " + SUFFIX, "Beakers",
                    null, "250 mL", ApparatusCondition.INTACT, 5, 0, 0, false), TECHNICIAN_ID);
            apparatusId = newestId("apparatus_items", "item_id");
            apparatusIds.add(apparatusId);
        } catch (SQLException e) {
            throw new AssertionError(e);
        }
    }

    @AfterEach
    void cleanUp() {
        try (Connection connection = Database.getConnection()) {
            for (int id : transactionIds) {
                exec(connection, "DELETE FROM notifications WHERE transaction_id = ?", id);
                exec(connection, "DELETE FROM damage_reports WHERE transaction_id = ?", id);
                exec(connection, "DELETE FROM activity_logs WHERE entity_type = 'BORROW_TRANSACTION' AND entity_id = ?", id);
                exec(connection, "DELETE FROM borrow_transactions WHERE transaction_id = ?", id);
            }
            for (int id : apparatusIds) {
                exec(connection, "DELETE FROM inventory_movements WHERE apparatus_item_id = ?", id);
                exec(connection, "DELETE FROM activity_logs WHERE entity_type = 'APPARATUS_ITEM' AND entity_id = ?", id);
                exec(connection, "DELETE FROM apparatus_items WHERE item_id = ?", id);
            }
            for (int id : notificationIds) {
                exec(connection, "DELETE FROM notifications WHERE notification_id = ?", id);
            }
        } catch (SQLException ignored) {
        }
    }

    @Test
    void submitApproveAndReadNotifications() throws SQLException {
        int adminUnreadBefore = NotificationDao.unreadCount(ADMIN_ID);
        int techUnreadBefore = NotificationDao.unreadCount(TECHNICIAN_ID);

        transactionId = BorrowDao.submit(BORROWER_ID, List.of(
                CartLine.apparatus(apparatusId, "Notif Beaker", 1, 5)),
                LocalDate.now().plusDays(7), "notif test");
        transactionIds.add(transactionId);

        assertTrue(NotificationDao.unreadCount(ADMIN_ID) > adminUnreadBefore);
        assertTrue(NotificationDao.unreadCount(TECHNICIAN_ID) > techUnreadBefore);

        int borrowerUnreadBefore = NotificationDao.unreadCount(BORROWER_ID);
        BorrowDao.decide(transactionId, TECHNICIAN_ID, true, "");

        assertTrue(NotificationDao.unreadCount(BORROWER_ID) > borrowerUnreadBefore);

        // mark one read updates count
        Notification first = NotificationDao.list(BORROWER_ID, false).stream().findFirst().orElseThrow();
        notificationIds.add(first.id());
        int before = NotificationDao.unreadCount(BORROWER_ID);
        NotificationDao.markRead(first.id(), BORROWER_ID);
        assertEquals(before - 1, NotificationDao.unreadCount(BORROWER_ID));

        // mark all read removes unread
        NotificationDao.markAllRead(BORROWER_ID);
        assertEquals(0, NotificationDao.unreadCount(BORROWER_ID));

        // ownership: another user cannot manage notification
        Notification n = NotificationDao.list(ADMIN_ID, false).stream().findFirst().orElse(null);
        if (n != null) {
            notificationIds.add(n.id());
            assertThrows(SQLException.class, () -> NotificationDao.setArchived(n.id(), true, BORROWER_ID));
        }

        // archive/restore notification preserves read status? archive then restore
        // use borrower's notification
        Notification bn = NotificationDao.list(BORROWER_ID, true, true).stream().findFirst().orElse(null);
        // not necessary
    }

    @Test
    void syncInventoryAlertsDoesNotDuplicate() throws SQLException {
        NotificationDao.syncInventoryAlerts(TECHNICIAN_ID);
        int count1 = NotificationDao.list(TECHNICIAN_ID, false).size();
        NotificationDao.syncInventoryAlerts(TECHNICIAN_ID);
        int count2 = NotificationDao.list(TECHNICIAN_ID, false).size();
        assertEquals(count1, count2);
    }

    private static boolean databaseAvailable() {
        try {
            Database.testConnection();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static int newestId(String table, String column) throws SQLException {
        try (Connection c = Database.getConnection();
             PreparedStatement s = c.prepareStatement("SELECT MAX(" + column + ") FROM " + table);
             java.sql.ResultSet r = s.executeQuery()) {
            r.next();
            return r.getInt(1);
        }
    }

    private static void exec(Connection connection, String sql, int id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            statement.executeUpdate();
        }
    }
}
