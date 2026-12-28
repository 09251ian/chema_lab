package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.model.ApparatusCondition;
import com.chemlab.model.ApparatusItem;
import com.chemlab.model.BorrowTransaction;
import com.chemlab.model.CartLine;
import com.chemlab.model.ClearanceSummary;
import com.chemlab.model.DamageReport;
import com.chemlab.model.Fine;
import com.chemlab.model.FinePayment;
import com.chemlab.model.FineStatus;
import com.chemlab.model.FineType;
import com.chemlab.model.PaymentMethod;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Live-database coverage for overdue fines, assessments, payments and clearance. */
class FineFlowTest {

    private static final int ADMIN_ID = 1;
    private static final int TECHNICIAN_ID = 2;
    private static final int BORROWER_ID = 334;
    private static final String SUFFIX = String.valueOf(System.nanoTime());

    private final List<Integer> apparatusIds = new ArrayList<>();
    private final List<Integer> transactionIds = new ArrayList<>();
    private String apparatusName;
    private int apparatusId;

    @BeforeEach
    void setUp() {
        Assumptions.assumeTrue(databaseAvailable(),
                "MySQL is not reachable; the fines test is skipped.");
        try {
            apparatusName = "Fine Test Beaker " + SUFFIX;
            ApparatusDao.create(new ApparatusItem(0, apparatusName, "Beakers", null, "250 mL",
                    ApparatusCondition.INTACT, 10, 0, 0, false), TECHNICIAN_ID);
            apparatusId = newestId("apparatus_items", "item_id");
            apparatusIds.add(apparatusId);
        } catch (SQLException e) {
            throw new AssertionError("Could not prepare the fines test", e);
        }
    }

    @AfterEach
    void cleanUp() {
        try (Connection connection = Database.getConnection()) {
            for (int transactionId : transactionIds) {
                exec(connection, "DELETE p FROM fine_payments p JOIN fines f"
                        + " ON f.fine_id = p.fine_id WHERE f.transaction_id = ?", transactionId);
                exec(connection, "DELETE FROM fines WHERE transaction_id = ?", transactionId);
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
        } catch (SQLException ignored) {
            // Cleanup is best effort; an assertion failure is the real result.
        }
    }

    @Test
    void onTimeReturnsDoNotCreateFines() throws SQLException {
        int todayId = borrowAndRelease(LocalDate.now());
        BorrowDao.processReturn(todayId, TECHNICIAN_ID, List.of(
                new ReturnLine(line(todayId).id(), BigDecimal.ONE, ReturnCondition.INTACT, null)));

        int tomorrowId = borrowAndRelease(LocalDate.now().plusDays(1));
        BorrowDao.processReturn(tomorrowId, TECHNICIAN_ID, List.of(
                new ReturnLine(line(tomorrowId).id(), BigDecimal.ONE, ReturnCondition.INTACT, null)));

        assertTrue(FineDao.list(null, null, null, BORROWER_ID).stream()
                .noneMatch(fine -> fine.transactionId() != null
                        && (fine.transactionId() == todayId || fine.transactionId() == tomorrowId)));
    }

    @Test
    void lateReturnCreatesOneFineAndPaymentsUpdateClearance() throws SQLException {
        int transactionId = borrowAndRelease(LocalDate.now().plusDays(1));
        setDueDate(transactionId, LocalDate.now().minusDays(3));
        BorrowDao.processReturn(transactionId, TECHNICIAN_ID, List.of(
                new ReturnLine(line(transactionId).id(), BigDecimal.ONE,
                        ReturnCondition.INTACT, "late but intact")));

        List<Fine> first = finesFor(transactionId);
        assertEquals(1, first.size());
        Fine overdue = first.get(0);
        assertEquals(FineType.OVERDUE, overdue.type());
        BigDecimal expected = FineDao.settings().overdueRatePerDay()
                .multiply(BigDecimal.valueOf(3)).setScale(2);
        assertEquals(0, expected.compareTo(overdue.amount()));
        assertFalse(BorrowDao.clearance(BORROWER_ID).cleared());

        FinePayment partial = FineDao.settleFine(overdue.id(), ADMIN_ID,
                new BigDecimal("25.00"), PaymentMethod.CASH, LocalDate.now(), "first payment");
        assertNotNull(partial.referenceNo());
        Fine afterPartial = FineDao.find(overdue.id());
        assertEquals(FineStatus.PARTIALLY_PAID, afterPartial.status());
        assertEquals(0, overdue.balance().subtract(new BigDecimal("25.00"))
                .compareTo(afterPartial.balance()));

        FinePayment finalPayment = FineDao.settleFine(overdue.id(), ADMIN_ID,
                afterPartial.balance(), PaymentMethod.CASH, LocalDate.now(), "final payment");
        assertNotNull(finalPayment.referenceNo());
        assertEquals(FineStatus.PAID, FineDao.find(overdue.id()).status());
        assertEquals(2, FineDao.paymentsForFine(overdue.id()).size());
        assertTrue(BorrowDao.clearance(BORROWER_ID).cleared());
    }

    @Test
    void damageRequiresAssessmentThenCanBePaidOrWaived() throws SQLException {
        int transactionId = borrowAndRelease(LocalDate.now().plusDays(7));
        BorrowDao.processReturn(transactionId, TECHNICIAN_ID, List.of(
                new ReturnLine(line(transactionId).id(), BigDecimal.ONE,
                        ReturnCondition.BROKEN, "dropped during use")));

        DamageReport report = DamageReportDao.list(true).stream()
                .filter(item -> apparatusName.equals(item.itemName()))
                .findFirst().orElseThrow(() -> new AssertionError("damage report missing"));
        assertTrue(FineDao.list(null, null, null, BORROWER_ID).stream()
                .noneMatch(fine -> fine.transactionId() != null
                        && fine.transactionId() == transactionId));

        int fineId = FineDao.assessDamage(report.id(), ADMIN_ID,
                new BigDecimal("175.50"), "Replacement cost approved by the manager");
        Fine fine = FineDao.find(fineId);
        assertEquals(FineType.BROKEN, fine.type());
        assertEquals(FineStatus.UNPAID, fine.status());
        assertFalse(BorrowDao.clearance(BORROWER_ID).cleared());
        assertTrue(DamageReportDao.list(true).stream()
                .noneMatch(item -> item.id() == report.id()));

        FineDao.waiveFine(fineId, ADMIN_ID, "Department accepted the loss");
        Fine waived = FineDao.find(fineId);
        assertEquals(FineStatus.WAIVED, waived.status());
        assertNotNull(waived.waiverReason());
        assertTrue(BorrowDao.clearance(BORROWER_ID).cleared());
    }

    @Test
    void overdueFineAccruesWhileTheItemIsStillOutstanding() throws SQLException {
        int transactionId = borrowAndRelease(LocalDate.now().plusDays(7));
        setDueDate(transactionId, LocalDate.now().minusDays(4));
        BigDecimal rate = FineDao.settings().overdueRatePerDay();

        assertEquals(1, FineDao.syncOverdueFines(TECHNICIAN_ID, BORROWER_ID));

        Fine overdue = finesFor(transactionId).stream()
                .filter(fine -> fine.type() == FineType.OVERDUE)
                .findFirst().orElseThrow(() -> new AssertionError("accrued fine missing"));
        assertEquals(0, rate.multiply(BigDecimal.valueOf(4)).compareTo(overdue.amount()));
        assertTrue(overdue.description().contains("still outstanding"));
        assertFalse(BorrowDao.clearance(BORROWER_ID).cleared());

        FineDao.settleFine(overdue.id(), ADMIN_ID, overdue.balance(), PaymentMethod.CASH,
                LocalDate.now(), "paid while the item was still out");
        assertEquals(FineStatus.PAID, FineDao.find(overdue.id()).status());
        assertFalse(BorrowDao.clearance(BORROWER_ID).cleared(),
                "a paid fine must not clear a borrower who still has the item");

        // The item comes back one day after the fine was paid: the same due date
        // now means five late days, so the fine re-opens for the extra day.
        setDueDate(transactionId, LocalDate.now().minusDays(5));
        BorrowDao.processReturn(transactionId, TECHNICIAN_ID, List.of(
                new ReturnLine(line(transactionId).id(), BigDecimal.ONE,
                        ReturnCondition.INTACT, "returned a day later")));

        Fine reaccrued = FineDao.find(overdue.id());
        assertEquals(0, rate.multiply(BigDecimal.valueOf(5)).compareTo(reaccrued.amount()));
        assertEquals(FineStatus.PARTIALLY_PAID, reaccrued.status());
        assertFalse(BorrowDao.clearance(BORROWER_ID).cleared());

        FineDao.settleFine(overdue.id(), ADMIN_ID, reaccrued.balance(), PaymentMethod.CASH,
                LocalDate.now(), "final day");
        assertEquals(FineStatus.PAID, FineDao.find(overdue.id()).status());
        assertTrue(BorrowDao.clearance(BORROWER_ID).cleared());
    }

    @Test
    void unreturnedItemBlocksClearanceEvenWithoutFines() throws SQLException {
        borrowAndRelease(LocalDate.now().plusDays(7));

        ClearanceSummary summary = BorrowDao.clearance(BORROWER_ID);
        assertFalse(summary.cleared());
        assertTrue(summary.reasons().stream()
                .anyMatch(reason -> reason.contains("have not been returned")));
    }

    @Test
    void bothFineTypesMustBeSettledAndPartialPaymentsStillBlock() throws SQLException {
        int damageTransaction = borrowAndRelease(LocalDate.now().plusDays(7));
        BorrowDao.processReturn(damageTransaction, TECHNICIAN_ID, List.of(
                new ReturnLine(line(damageTransaction).id(), BigDecimal.ONE,
                        ReturnCondition.BROKEN, "cracked during use")));
        DamageReport report = DamageReportDao.list(true).stream()
                .filter(item -> apparatusName.equals(item.itemName()))
                .findFirst().orElseThrow(() -> new AssertionError("damage report missing"));
        int damageFineId = FineDao.assessDamage(report.id(), ADMIN_ID,
                new BigDecimal("200.00"), "Replacement cost approved");

        int overdueTransaction = borrowAndRelease(LocalDate.now().plusDays(7));
        setDueDate(overdueTransaction, LocalDate.now().minusDays(2));
        FineDao.syncOverdueFines(TECHNICIAN_ID, BORROWER_ID);
        Fine overdue = finesFor(overdueTransaction).stream()
                .filter(fine -> fine.type() == FineType.OVERDUE)
                .findFirst().orElseThrow();

        ClearanceSummary both = BorrowDao.clearance(BORROWER_ID);
        assertFalse(both.cleared());
        assertTrue(both.reasons().stream().anyMatch(reason -> reason.contains("overdue fine")));
        assertTrue(both.reasons().stream()
                .anyMatch(reason -> reason.contains("damaged or broken apparatus fine")));

        FineDao.settleFine(damageFineId, ADMIN_ID, new BigDecimal("50.00"),
                PaymentMethod.CASH, LocalDate.now(), "part payment");
        FineDao.settleFine(overdue.id(), ADMIN_ID, overdue.balance(), PaymentMethod.CASH,
                LocalDate.now(), "overdue settled");

        ClearanceSummary afterOverdue = BorrowDao.clearance(BORROWER_ID);
        assertFalse(afterOverdue.cleared());
        assertTrue(afterOverdue.reasons().stream()
                .anyMatch(reason -> reason.contains("damaged or broken apparatus fine")));

        Fine damaged = FineDao.find(damageFineId);
        assertEquals(FineStatus.PARTIALLY_PAID, damaged.status());
        FineDao.settleFine(damageFineId, ADMIN_ID, damaged.balance(), PaymentMethod.CASH,
                LocalDate.now(), "settled in full");
        assertEquals(FineStatus.PAID, FineDao.find(damageFineId).status());
        assertFalse(BorrowDao.clearance(BORROWER_ID).cleared(),
                "the overdue item is still with the borrower");

        BorrowDao.processReturn(overdueTransaction, TECHNICIAN_ID, List.of(
                new ReturnLine(line(overdueTransaction).id(), BigDecimal.ONE,
                        ReturnCondition.INTACT, null)));
        Fine reaccrued = FineDao.find(overdue.id());
        if (reaccrued.balance().signum() > 0) {
            FineDao.settleFine(overdue.id(), ADMIN_ID, reaccrued.balance(),
                    PaymentMethod.CASH, LocalDate.now(), "last late day");
        }
        assertTrue(BorrowDao.clearance(BORROWER_ID).cleared());
    }

    @Test
    void clearanceSummaryReportsEveryLiveObligation() throws SQLException {
        int transactionId = borrowAndRelease(LocalDate.now().plusDays(7));
        setDueDate(transactionId, LocalDate.now().minusDays(2));
        FineDao.syncOverdueFines(TECHNICIAN_ID, BORROWER_ID);

        ClearanceSummary summary = BorrowDao.clearance(BORROWER_ID);
        assertEquals(BORROWER_ID, summary.borrowerId());
        assertFalse(summary.borrowerName().isBlank());
        assertEquals(1, summary.outstandingUnits());
        assertEquals(1, summary.outstandingLoans());
        assertEquals(1, summary.overdueTransactions());
        assertEquals(0, summary.unresolvedDamageReports());
        assertEquals(1, summary.overdueFineCount());
        assertEquals(0, summary.damageFineCount());
        assertEquals(0, BigDecimal.ZERO.compareTo(summary.damageFineBalance()));
        assertEquals(0, summary.unreleasedRequests());
        BigDecimal expected = FineDao.settings().overdueRatePerDay()
                .multiply(BigDecimal.valueOf(2)).setScale(2);
        assertEquals(0, expected.compareTo(summary.overdueFineBalance()));
        assertEquals(0, expected.compareTo(summary.outstandingFines()));
        assertFalse(summary.cleared());

        Fine fine = finesFor(transactionId).get(0);
        FineDao.settleFine(fine.id(), ADMIN_ID, fine.balance(), PaymentMethod.CASH,
                LocalDate.now(), "settled while the item is still out");
        assertFalse(BorrowDao.clearance(BORROWER_ID).cleared(),
                "a paid fine must not clear a borrower who still has the item");

        BorrowDao.processReturn(transactionId, TECHNICIAN_ID, List.of(
                new ReturnLine(line(transactionId).id(), BigDecimal.ONE,
                        ReturnCondition.INTACT, null)));
        assertTrue(BorrowDao.clearance(BORROWER_ID).cleared());
    }

    @Test
    void dismissedDamageReportDoesNotBlockClearance() throws SQLException {
        int transactionId = borrowAndRelease(LocalDate.now().plusDays(7));
        BorrowDao.processReturn(transactionId, TECHNICIAN_ID, List.of(
                new ReturnLine(line(transactionId).id(), BigDecimal.ONE,
                        ReturnCondition.BROKEN, "cracked before the lab session")));
        DamageReport report = openDamageReport();

        ClearanceSummary open = BorrowDao.clearance(BORROWER_ID);
        assertEquals(1, open.unresolvedDamageReports());
        assertFalse(open.cleared());

        FineDao.dismissDamage(report.id(), ADMIN_ID, "Pre-existing chip; no penalty");

        ClearanceSummary dismissed = BorrowDao.clearance(BORROWER_ID);
        assertEquals(0, dismissed.unresolvedDamageReports());
        assertEquals(0, dismissed.damageFineCount());
        assertEquals(0, BigDecimal.ZERO.compareTo(dismissed.damageFineBalance()));
        assertTrue(dismissed.cleared());
    }

    @Test
    void damageFineBlocksUntilItIsPaidInFull() throws SQLException {
        int transactionId = borrowAndRelease(LocalDate.now().plusDays(7));
        BorrowDao.processReturn(transactionId, TECHNICIAN_ID, List.of(
                new ReturnLine(line(transactionId).id(), BigDecimal.ONE,
                        ReturnCondition.BROKEN, "dropped during the experiment")));
        DamageReport report = openDamageReport();
        int fineId = FineDao.assessDamage(report.id(), ADMIN_ID, new BigDecimal("120.00"),
                "Replacement cost approved by the manager");

        ClearanceSummary assessed = BorrowDao.clearance(BORROWER_ID);
        assertEquals(0, assessed.unresolvedDamageReports(),
                "an assessed report is no longer an unresolved report");
        assertEquals(1, assessed.damageFineCount());
        assertEquals(0, new BigDecimal("120.00").compareTo(assessed.damageFineBalance()));
        assertFalse(assessed.cleared());

        FineDao.settleFine(fineId, ADMIN_ID, new BigDecimal("70.00"), PaymentMethod.CASH,
                LocalDate.now(), "first instalment");
        ClearanceSummary partial = BorrowDao.clearance(BORROWER_ID);
        assertEquals(1, partial.damageFineCount());
        assertEquals(0, new BigDecimal("50.00").compareTo(partial.damageFineBalance()));
        assertFalse(partial.cleared());

        FineDao.settleFine(fineId, ADMIN_ID, new BigDecimal("50.00"), PaymentMethod.CASH,
                LocalDate.now(), "final instalment");
        ClearanceSummary paid = BorrowDao.clearance(BORROWER_ID);
        assertEquals(0, paid.damageFineCount());
        assertEquals(0, BigDecimal.ZERO.compareTo(paid.damageFineBalance()));
        assertTrue(paid.cleared());
    }

    @Test
    void unreleasedRequestBlocksClearanceUntilCancelled() throws SQLException {
        int transactionId = BorrowDao.submit(BORROWER_ID, List.of(
                        CartLine.apparatus(apparatusId, apparatusName, 1, 10)),
                LocalDate.now().plusDays(7), "awaiting release");
        transactionIds.add(transactionId);

        ClearanceSummary pending = BorrowDao.clearance(BORROWER_ID);
        assertEquals(1, pending.unreleasedRequests());
        assertFalse(pending.cleared());
        assertTrue(pending.reasons().stream()
                .anyMatch(reason -> reason.contains("have not been released")));

        BorrowDao.cancel(transactionId, BORROWER_ID);

        ClearanceSummary cancelled = BorrowDao.clearance(BORROWER_ID);
        assertEquals(0, cancelled.unreleasedRequests());
        assertTrue(cancelled.cleared());
    }

    @Test
    void missingBorrowerAccountFailsInsteadOfReportingCleared() {
        assertThrows(SQLException.class, () -> BorrowDao.clearance(Integer.MAX_VALUE));
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private int borrowAndRelease(LocalDate due) throws SQLException {
        int transactionId = BorrowDao.submit(BORROWER_ID, List.of(
                        CartLine.apparatus(apparatusId, apparatusName, 1, 10)),
                due, "fine flow test");
        transactionIds.add(transactionId);
        BorrowDao.decide(transactionId, TECHNICIAN_ID, true, "");
        BorrowDao.release(transactionId, TECHNICIAN_ID, due);
        return transactionId;
    }

    private TransactionDetail line(int transactionId) throws SQLException {
        return BorrowDao.details(transactionId).stream()
                .filter(TransactionDetail::apparatus).findFirst().orElseThrow();
    }

    private DamageReport openDamageReport() throws SQLException {
        return DamageReportDao.list(true).stream()
                .filter(item -> apparatusName.equals(item.itemName()))
                .findFirst().orElseThrow(() -> new AssertionError("damage report missing"));
    }

    private List<Fine> finesFor(int transactionId) throws SQLException {
        return FineDao.list(null, null, null, BORROWER_ID).stream()
                .filter(fine -> fine.transactionId() != null
                        && fine.transactionId() == transactionId)
                .toList();
    }

    private static void setDueDate(int transactionId, LocalDate due) throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE borrow_transactions SET expected_return_date = ?"
                             + " WHERE transaction_id = ?")) {
            statement.setDate(1, java.sql.Date.valueOf(due));
            statement.setInt(2, transactionId);
            statement.executeUpdate();
        }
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
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT MAX(" + column + ") FROM " + table);
             ResultSet rows = statement.executeQuery()) {
            rows.next();
            return rows.getInt(1);
        }
    }

    private static void exec(Connection connection, String sql, int id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            statement.executeUpdate();
        }
    }
}
