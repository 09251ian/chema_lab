package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.model.ApparatusCondition;
import com.chemlab.model.ApparatusItem;
import com.chemlab.model.BorrowStatus;
import com.chemlab.model.BorrowTransaction;
import com.chemlab.model.CartLine;
import com.chemlab.model.ClearanceSummary;
import com.chemlab.model.DamageReport;
import com.chemlab.model.Reagent;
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

/**
 * End-to-end workflow against the live MySQL database.
 *
 * <p>The test is skipped (not failed) when MySQL is unreachable, so a build on a
 * machine without the lab database still passes. Every row it creates is removed
 * afterwards, including the transactions, movements and log entries.</p>
 */
class BorrowWorkflowTest {

    private static final int TECHNICIAN_ID = 2;
    private static final int BORROWER_ID = 334;
    private static final String SUFFIX = String.valueOf(System.nanoTime());

    private final List<Integer> apparatusIds = new ArrayList<>();
    private final List<Integer> reagentIds = new ArrayList<>();
    private final List<Integer> transactionIds = new ArrayList<>();

    private String apparatusName;
    private int apparatusId;
    private int reagentId;

    @BeforeEach
    void setUp() {
        Assumptions.assumeTrue(databaseAvailable(),
                "MySQL is not reachable; the workflow test is skipped.");
        try {
            apparatusName = "Test Beaker " + SUFFIX;
            ApparatusDao.create(new ApparatusItem(0, apparatusName, "Beakers", null, "250 mL",
                    ApparatusCondition.INTACT, 4, 0, 0, false), TECHNICIAN_ID);
            apparatusId = newestId("apparatus_items", "item_id");
            apparatusIds.add(apparatusId);

            ReagentDao.create(new Reagent(0, "Test Reagent " + SUFFIX, "TR", "1 M",
                    new BigDecimal("100"), "mL", LocalDate.now().plusYears(1),
                    new BigDecimal("10"), false, null, false), TECHNICIAN_ID);
            reagentId = newestId("reagents", "reagent_id");
            reagentIds.add(reagentId);
        } catch (SQLException e) {
            throw new AssertionError("Could not prepare the workflow test", e);
        }
    }

    @AfterEach
    void cleanUp() {
        try (Connection connection = Database.getConnection()) {
            for (int transactionId : transactionIds) {
                exec(connection, "DELETE FROM damage_reports WHERE transaction_id = ?", transactionId);
                exec(connection, "DELETE FROM activity_logs"
                        + " WHERE entity_type = 'BORROW_TRANSACTION' AND entity_id = ?", transactionId);
                exec(connection, "DELETE FROM borrow_transactions WHERE transaction_id = ?", transactionId);
            }
            for (int id : apparatusIds) {
                exec(connection, "DELETE FROM inventory_movements WHERE apparatus_item_id = ?", id);
                exec(connection, "DELETE FROM activity_logs"
                        + " WHERE entity_type = 'APPARATUS_ITEM' AND entity_id = ?", id);
                exec(connection, "DELETE FROM apparatus_items WHERE item_id = ?", id);
            }
            for (int id : reagentIds) {
                exec(connection, "DELETE FROM inventory_movements WHERE reagent_id = ?", id);
                exec(connection, "DELETE FROM activity_logs"
                        + " WHERE entity_type = 'REAGENT' AND entity_id = ?", id);
                exec(connection, "DELETE FROM reagents WHERE reagent_id = ?", id);
            }
        } catch (SQLException ignored) {
            // Cleanup is best effort; a failed assertion above is the real result.
        }
    }

    @Test
    void fullLifecycleUpdatesStockLedgerAndClearance() throws SQLException {
        int transactionId = BorrowDao.submit(BORROWER_ID, List.of(
                        CartLine.apparatus(apparatusId, apparatusName, 2, 4),
                        CartLine.reagent(reagentId, "Test Reagent", "mL",
                                new BigDecimal("25"), new BigDecimal("100"))),
                LocalDate.now().plusDays(7), "workflow test");
        transactionIds.add(transactionId);

        BorrowTransaction pending = find(BorrowDao.listForBorrower(BORROWER_ID), transactionId);
        assertEquals(BorrowStatus.PENDING, pending.status());
        assertEquals(2, pending.lineCount());

        // Authorization is enforced in the DAO, not only in the UI.
        assertThrows(SQLException.class,
                () -> BorrowDao.decide(transactionId, BORROWER_ID, true, ""));
        assertThrows(SQLException.class,
                () -> BorrowDao.release(transactionId, BORROWER_ID, LocalDate.now().plusDays(3)));

        BorrowDao.decide(transactionId, TECHNICIAN_ID, true, "");
        assertEquals(BorrowStatus.APPROVED,
                find(BorrowDao.listForBorrower(BORROWER_ID), transactionId).status());
        // A second decision must not be possible.
        assertThrows(SQLException.class,
                () -> BorrowDao.decide(transactionId, TECHNICIAN_ID, true, ""));

        BorrowDao.release(transactionId, TECHNICIAN_ID, LocalDate.now().plusDays(7));
        assertEquals(BorrowStatus.BORROWED,
                find(BorrowDao.listForBorrower(BORROWER_ID), transactionId).status());

        ApparatusItem released = apparatus();
        assertEquals(2, released.available());
        assertEquals(2, released.borrowed());
        assertEquals(0, released.unavailable());
        assertEquals(0, new BigDecimal("75").compareTo(reagentQuantity(reagentId)));

        TransactionDetail apparatusLine = BorrowDao.details(transactionId).stream()
                .filter(TransactionDetail::apparatus).findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("2").compareTo(apparatusLine.outstanding()));

        // Returning more than was released is refused.
        assertThrows(SQLException.class, () -> BorrowDao.processReturn(transactionId,
                TECHNICIAN_ID, List.of(new ReturnLine(apparatusLine.id(), new BigDecimal("5"),
                        ReturnCondition.INTACT, null))));

        BorrowDao.processReturn(transactionId, TECHNICIAN_ID, List.of(
                new ReturnLine(apparatusLine.id(), BigDecimal.ONE, ReturnCondition.INTACT,
                        "one returned")));
        assertEquals(BorrowStatus.PARTIALLY_RETURNED,
                find(BorrowDao.listForBorrower(BORROWER_ID), transactionId).status());
        ApparatusItem partial = apparatus();
        assertEquals(3, partial.available());
        assertEquals(1, partial.borrowed());

        BorrowDao.processReturn(transactionId, TECHNICIAN_ID, List.of(
                new ReturnLine(apparatusLine.id(), BigDecimal.ONE, ReturnCondition.BROKEN,
                        "cracked during use")));
        assertEquals(BorrowStatus.RETURNED,
                find(BorrowDao.listForBorrower(BORROWER_ID), transactionId).status());
        ApparatusItem broken = apparatus();
        assertEquals(3, broken.available());
        assertEquals(0, broken.borrowed());
        assertEquals(1, broken.unavailable());

        // The returns ledger is authoritative and agrees with the cached total.
        assertEquals(2, returnRows(transactionId));
        assertEquals(0, new BigDecimal("2").compareTo(BorrowDao.details(transactionId).stream()
                .filter(TransactionDetail::apparatus).findFirst().orElseThrow()
                .quantityReturned()));
        // Consumables are never restored by a return.
        assertEquals(0, new BigDecimal("75").compareTo(reagentQuantity(reagentId)));

        // The unresolved damage obligation blocks clearance until it is settled.
        ClearanceSummary beforeSettle = BorrowDao.clearance(BORROWER_ID);
        assertFalse(beforeSettle.cleared());
        assertTrue(beforeSettle.reasons().stream().anyMatch(r -> r.contains("damage")));

        DamageReport damage = DamageReportDao.list(true).stream()
                .filter(report -> apparatusName.equals(report.itemName()))
                .findFirst().orElseThrow(() -> new AssertionError("damage report missing"));
        DamageReportDao.settle(damage.id(), TECHNICIAN_ID);

        ClearanceSummary afterSettle = BorrowDao.clearance(BORROWER_ID);
        assertTrue(afterSettle.reasons().stream().noneMatch(r -> r.contains("damage")));
        assertTrue(movementRows(transactionId) >= 4);
    }

    @Test
    void submissionRejectsInvalidQuantitiesAndExpiredReagents() throws SQLException {
        // More than the stock allows.
        assertThrows(SQLException.class, () -> BorrowDao.submit(BORROWER_ID, List.of(
                        CartLine.apparatus(apparatusId, apparatusName, 9, 9)),
                null, null));
        // Zero quantity.
        assertThrows(SQLException.class, () -> BorrowDao.submit(BORROWER_ID, List.of(
                        CartLine.apparatus(apparatusId, apparatusName, 0, 4)),
                null, null));
        // Fractional apparatus units.
        assertThrows(SQLException.class, () -> BorrowDao.submit(BORROWER_ID, List.of(
                        new CartLine("APPARATUS", apparatusId, apparatusName, null,
                                new BigDecimal("1.5"), BigDecimal.valueOf(4))),
                null, null));
        // The same item twice in one cart.
        assertThrows(SQLException.class, () -> BorrowDao.submit(BORROWER_ID, List.of(
                        CartLine.apparatus(apparatusId, apparatusName, 1, 4),
                        CartLine.apparatus(apparatusId, apparatusName, 1, 4)),
                null, null));

        // An expired reagent is locked out at submission, not only in the UI.
        ReagentDao.create(new Reagent(0, "Expired Reagent " + SUFFIX, "ER", "1 M",
                new BigDecimal("50"), "mL", LocalDate.now().minusDays(1), BigDecimal.ZERO,
                false, null, false), TECHNICIAN_ID);
        int expiredId = newestId("reagents", "reagent_id");
        reagentIds.add(expiredId);
        SQLException failure = assertThrows(SQLException.class, () -> BorrowDao.submit(BORROWER_ID,
                List.of(CartLine.reagent(expiredId, "Expired Reagent", "mL",
                        BigDecimal.ONE, new BigDecimal("50"))), null, null));
        assertTrue(failure.getMessage().toLowerCase().contains("expired"));
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static boolean databaseAvailable() {
        try {
            Database.testConnection();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private ApparatusItem apparatus() throws SQLException {
        return ApparatusDao.list(false, "").stream()
                .filter(item -> item.id() == apparatusId)
                .findFirst().orElseThrow(() -> new AssertionError("apparatus missing"));
    }

    private static BigDecimal reagentQuantity(int id) throws SQLException {
        return ReagentDao.list(false, "").stream()
                .filter(reagent -> reagent.id() == id)
                .findFirst().orElseThrow(() -> new AssertionError("reagent missing"))
                .quantity();
    }

    private static BorrowTransaction find(List<BorrowTransaction> transactions, int id) {
        return transactions.stream().filter(transaction -> transaction.id() == id)
                .findFirst().orElseThrow(() -> new AssertionError("transaction missing"));
    }

    private static int newestId(String table, String column) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT MAX(" + column + ") FROM " + table);
             ResultSet rows = statement.executeQuery()) {
            rows.next();
            return rows.getInt(1);
        }
    }

    private static int returnRows(int transactionId) throws SQLException {
        return count("SELECT COUNT(*) FROM returns WHERE transaction_id = ?", transactionId);
    }

    private static int movementRows(int transactionId) throws SQLException {
        return count("SELECT COUNT(*) FROM inventory_movements WHERE transaction_id = ?",
                transactionId);
    }

    private static int count(String sql, int id) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    private static void exec(Connection connection, String sql, int id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            statement.executeUpdate();
        }
    }
}
