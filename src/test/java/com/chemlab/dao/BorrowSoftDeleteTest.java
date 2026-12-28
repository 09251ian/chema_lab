package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.model.ApparatusCondition;
import com.chemlab.model.ApparatusItem;
import com.chemlab.model.BorrowStatus;
import com.chemlab.model.BorrowTransaction;
import com.chemlab.model.CartLine;
import com.chemlab.model.ReturnCondition;
import com.chemlab.model.ReturnLine;
import com.chemlab.model.TransactionDetail;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BorrowSoftDeleteTest {

    private static final int TECHNICIAN_ID = 2;
    private static final int BORROWER_ID = 333;
    private static final String SUFFIX = String.valueOf(System.nanoTime());

    private int apparatusId;
    private int transactionId;
    private final List<Integer> apparatusIds = new ArrayList<>();
    private final List<Integer> transactionIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        Assumptions.assumeTrue(databaseAvailable(), "MySQL is not reachable");
        try {
            ApparatusDao.create(new ApparatusItem(0, "SoftDelete Beaker " + SUFFIX, "Beakers",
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
                exec(connection, "DELETE FROM damage_reports WHERE transaction_id = ?", id);
                exec(connection, "DELETE FROM activity_logs WHERE entity_type = 'BORROW_TRANSACTION' AND entity_id = ?", id);
                exec(connection, "DELETE FROM borrow_transactions WHERE transaction_id = ?", id);
            }
            for (int id : apparatusIds) {
                exec(connection, "DELETE FROM inventory_movements WHERE apparatus_item_id = ?", id);
                exec(connection, "DELETE FROM activity_logs WHERE entity_type = 'APPARATUS_ITEM' AND entity_id = ?", id);
                exec(connection, "DELETE FROM apparatus_items WHERE item_id = ?", id);
            }
        } catch (SQLException ignored) {
        }
    }

    @Test
    void archiveAndRestorePreserveInventory() throws SQLException {
        transactionId = BorrowDao.submit(BORROWER_ID, List.of(
                CartLine.apparatus(apparatusId, "SoftDelete Beaker", 2, 5)),
                LocalDate.now().plusDays(7), "soft delete test");
        transactionIds.add(transactionId);

        BorrowDao.decide(transactionId, TECHNICIAN_ID, true, "");
        BorrowDao.release(transactionId, TECHNICIAN_ID, LocalDate.now().plusDays(7));

        // active transaction cannot be archived
        assertThrows(SQLException.class,
                () -> BorrowDao.setArchived(transactionId, true, BORROWER_ID));

        // return all items so the transaction becomes final
        TransactionDetail line = BorrowDao.details(transactionId).stream()
                .filter(TransactionDetail::apparatus).findFirst().orElseThrow();
        BorrowDao.processReturn(transactionId, TECHNICIAN_ID, List.of(
                new ReturnLine(line.id(), new BigDecimal("2"), ReturnCondition.INTACT, "ok")));

        assertEquals(BorrowStatus.RETURNED, find(BorrowDao.listForBorrower(BORROWER_ID), transactionId).status());

        int availableBefore = apparatusAvailable(apparatusId);
        int borrowedBefore = apparatusBorrowed(apparatusId);

        // archive hides from normal list
        BorrowDao.setArchived(transactionId, true, BORROWER_ID);
        assertTrue(BorrowDao.listForBorrower(BORROWER_ID).stream()
                .noneMatch(t -> t.id() == transactionId));
        assertTrue(BorrowDao.listForBorrower(BORROWER_ID, true).stream()
                .anyMatch(t -> t.id() == transactionId));

        assertEquals(availableBefore, apparatusAvailable(apparatusId));
        assertEquals(borrowedBefore, apparatusBorrowed(apparatusId));

        // restore returns to normal list
        BorrowDao.setArchived(transactionId, false, BORROWER_ID);
        assertTrue(BorrowDao.listForBorrower(BORROWER_ID).stream()
                .anyMatch(t -> t.id() == transactionId));

        assertEquals(availableBefore, apparatusAvailable(apparatusId));
        assertEquals(borrowedBefore, apparatusBorrowed(apparatusId));

        // other user cannot archive
        assertThrows(SQLException.class,
                () -> BorrowDao.setArchived(transactionId, true, 4));
    }

    private static boolean databaseAvailable() {
        try {
            Database.testConnection();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static BorrowTransaction find(List<BorrowTransaction> transactions, int id) {
        return transactions.stream().filter(t -> t.id() == id).findFirst()
                .orElseThrow(() -> new AssertionError("transaction missing"));
    }

    private static int apparatusAvailable(int id) throws SQLException {
        return apparatusField(id, "available_quantity");
    }

    private static int apparatusBorrowed(int id) throws SQLException {
        return apparatusField(id, "borrowed_quantity");
    }

    private static int apparatusField(int id, String column) throws SQLException {
        try (Connection c = Database.getConnection();
             PreparedStatement s = c.prepareStatement(
                     "SELECT " + column + " FROM apparatus_items WHERE item_id = ?")) {
            s.setInt(1, id);
            try (ResultSet r = s.executeQuery()) {
                r.next();
                return r.getInt(1);
            }
        }
    }

    private static int newestId(String table, String column) throws SQLException {
        try (Connection c = Database.getConnection();
             PreparedStatement s = c.prepareStatement("SELECT MAX(" + column + ") FROM " + table);
             ResultSet r = s.executeQuery()) {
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
