package com.chemlab.dao;

import com.chemlab.model.BorrowStatus;
import com.chemlab.model.BorrowTransaction;
import com.chemlab.model.CartLine;
import com.chemlab.model.ClearanceSummary;
import com.chemlab.model.ReturnCondition;
import com.chemlab.model.ReturnLine;
import com.chemlab.model.TransactionDetail;
import com.chemlab.db.Database;
import com.chemlab.model.ApparatusCondition;
import com.chemlab.model.Role;
import com.chemlab.security.Authorization;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Core borrowing workflow: submission, review, release, returns, overdue and
 * clearance.
 *
 * <p>Every write here runs inside {@link Database#inTransaction} and locks the
 * transaction row and each inventory row it touches with {@code SELECT ... FOR
 * UPDATE}, so two technicians cannot release or return the same units twice.</p>
 */
public final class BorrowDao {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final int OPEN_LOAN_LIMIT = 200;

    private static final String TX_COLUMNS = """
            SELECT t.transaction_id, t.transaction_no, t.borrower_id,
                   b.full_name AS borrower_name,
                   b.contact_number AS borrower_contact_number,
                   b.id_number AS borrower_id_number,
                   t.status, t.requested_at,
                   rv.full_name AS reviewer_name, t.reviewed_at,
                   rl.full_name AS releaser_name, t.release_date,
                   t.expected_return_date, t.remarks,
                   (SELECT COUNT(*) FROM transaction_details d
                     WHERE d.transaction_id = t.transaction_id) AS line_count,
                   (SELECT COALESCE(SUM(d.quantity - d.quantity_returned), 0)
                      FROM transaction_details d
                     WHERE d.transaction_id = t.transaction_id
                       AND d.item_type = 'APPARATUS') AS outstanding_units
            FROM borrow_transactions t
            JOIN users b ON b.user_id = t.borrower_id
            LEFT JOIN users rv ON rv.user_id = t.reviewed_by
            LEFT JOIN users rl ON rl.user_id = t.released_by
            """;

    private BorrowDao() {
    }

    // ------------------------------------------------------------------
    // Submission
    // ------------------------------------------------------------------

    /**
     * Validates the whole cart and saves it as one PENDING transaction, or saves
     * nothing. Returns the new transaction id.
     */
    public static int submit(int borrowerId, List<CartLine> lines, LocalDate expectedReturn,
                             String remarks) throws SQLException {
        if (lines == null || lines.isEmpty()) {
            throw new SQLException("Add at least one item to the borrowing cart.");
        }
        LocalDate due = expectedReturn == null ? LocalDate.now().plusDays(7) : expectedReturn;
        if (due.isBefore(LocalDate.now())) {
            throw new SQLException("The expected return date cannot be in the past.");
        }
        Set<String> seen = new HashSet<>();
        for (CartLine line : lines) {
            if (line == null) {
                throw new SQLException("The borrowing cart contains an empty line.");
            }
            if (!seen.add(line.key())) {
                throw new SQLException("\"" + line.name()
                        + "\" appears twice in the cart. Combine it into one line.");
            }
            if (line.safeQuantity().signum() <= 0) {
                throw new SQLException("Quantities must be greater than zero.");
            }
            if (line.apparatus()) {
                requireWholeUnits(line.safeQuantity(), line.name());
            }
        }

        int[] created = new int[1];
        Database.inTransaction(connection -> {
            Authorization.requireBorrower(connection, borrowerId);
            String borrowerName = userName(connection, borrowerId);
            int transactionId = insertTransaction(connection, borrowerId, due, remarks);
            for (CartLine line : lines) {
                if (line.apparatus()) {
                    addApparatusLine(connection, transactionId, line);
                } else {
                    addReagentLine(connection, transactionId, line);
                }
            }
            String number = transactionNumber(connection, transactionId);
            ActivityLogDao.log(connection, borrowerId, "SUBMIT_REQUEST", "BORROW_TRANSACTION",
                    transactionId, null,
                    number + ": " + lines.size() + " item line(s) requested by " + borrowerName);
            NotificationDao.notifyStaff(connection, "New borrowing request",
                    borrowerName + " submitted " + number + " with " + lines.size()
                            + " item line(s). Review it in the borrowing desk.",
                    "REQUEST", transactionId);
            created[0] = transactionId;
        });
        return created[0];
    }

    private static int insertTransaction(Connection connection, int borrowerId, LocalDate due,
                                         String remarks) throws SQLException {
        // The number is derived from the generated id, so the row is inserted with a
        // unique placeholder first and renamed inside the same transaction.
        String sql = """
                INSERT INTO borrow_transactions
                    (transaction_no, borrower_id, status, expected_return_date, remarks)
                VALUES (LEFT(REPLACE(UUID(), '-', ''), 20), ?, 'PENDING', ?, ?)
                """;
        int id;
        try (PreparedStatement statement = connection.prepareStatement(
                sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, borrowerId);
            statement.setDate(2, Date.valueOf(due));
            if (remarks == null || remarks.isBlank()) {
                statement.setNull(3, Types.VARCHAR);
            } else {
                statement.setString(3, remarks.trim());
            }
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                id = keys.getInt(1);
            }
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE borrow_transactions SET transaction_no = ? WHERE transaction_id = ?")) {
            statement.setString(1, "TXN-" + String.format(Locale.ROOT, "%04d", id));
            statement.setInt(2, id);
            statement.executeUpdate();
        }
        return id;
    }

    private static void addApparatusLine(Connection connection, int transactionId, CartLine line)
            throws SQLException {
        requireWholeUnits(line.safeQuantity(), line.name());
        LockedApparatus item = lockApparatus(connection, line.itemId());
        String lockout = apparatusLockout(item);
        if (lockout != null) {
            throw new SQLException(lockout);
        }
        if (line.safeQuantity().compareTo(BigDecimal.valueOf(item.available())) > 0) {
            throw new SQLException("Only " + item.available() + " unit(s) of \"" + item.name()
                    + "\" are available.");
        }
        insertDetail(connection, transactionId, "APPARATUS", item.id(), null, line.safeQuantity());
    }

    private static void addReagentLine(Connection connection, int transactionId, CartLine line)
            throws SQLException {
        LockedReagent reagent = lockReagent(connection, line.itemId());
        String lockout = reagentLockout(reagent);
        if (lockout != null) {
            throw new SQLException(lockout);
        }
        if (line.safeQuantity().compareTo(reagent.quantity()) > 0) {
            throw new SQLException("Only " + text(reagent.quantity()) + " " + reagent.unit()
                    + " of \"" + reagent.name() + "\" is available.");
        }
        insertDetail(connection, transactionId, "REAGENT", null, reagent.id(), line.safeQuantity());
    }

    private static void insertDetail(Connection connection, int transactionId, String itemType,
                                     Integer apparatusId, Integer reagentId, BigDecimal quantity)
            throws SQLException {
        String sql = """
                INSERT INTO transaction_details
                    (transaction_id, item_type, apparatus_item_id, reagent_id, quantity)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, transactionId);
            statement.setString(2, itemType);
            if (apparatusId == null) {
                statement.setNull(3, Types.INTEGER);
            } else {
                statement.setInt(3, apparatusId);
            }
            if (reagentId == null) {
                statement.setNull(4, Types.INTEGER);
            } else {
                statement.setInt(4, reagentId);
            }
            statement.setBigDecimal(5, quantity);
            statement.executeUpdate();
        }
    }

    // ------------------------------------------------------------------
    // Review
    // ------------------------------------------------------------------

    public static void decide(int transactionId, int reviewerId, boolean approve, String notes)
            throws SQLException {
        String cleanNotes = notes == null ? "" : notes.trim();
        if (!approve && cleanNotes.isEmpty()) {
            throw new SQLException("Enter a reason for rejecting the request.");
        }
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, reviewerId);
            LockedTransaction transaction = lockTransaction(connection, transactionId);
            if (transaction.status() != BorrowStatus.PENDING) {
                throw new SQLException("This request is already "
                        + transaction.status().label().toLowerCase(Locale.ROOT)
                        + " and cannot be reviewed again.");
            }
            if (transaction.borrowerId() == reviewerId) {
                throw new SQLException("You cannot review your own borrowing request.");
            }
            if (approve) {
                // Approval is not a stock movement, but the latest availability is
                // still re-checked here so a request cannot be approved after the
                // stock it needs has been consumed by another release.
                for (TransactionDetail detail : details(connection, transactionId)) {
                    if (detail.apparatus()) {
                        requireWholeUnits(detail.quantity(), detail.name());
                        LockedApparatus item = lockApparatus(connection, detail.itemId());
                        int units = detail.quantity().intValueExact();
                        if (units > item.available()) {
                            throw new SQLException("Only " + item.available()
                                    + " unit(s) of \"" + item.name()
                                    + "\" are available now; this request cannot be approved.");
                        }
                    } else {
                        LockedReagent reagent = lockReagent(connection, detail.itemId());
                        if (detail.quantity().compareTo(reagent.quantity()) > 0) {
                            throw new SQLException("Only " + text(reagent.quantity()) + " "
                                    + reagent.unit() + " of \"" + reagent.name()
                                    + "\" is available now; this request cannot be approved.");
                        }
                    }
                }
            }
            String status = approve ? "APPROVED" : "REJECTED";
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE borrow_transactions
                    SET status = ?, reviewed_by = ?, reviewed_at = NOW(),
                        remarks = COALESCE(NULLIF(?, ''), remarks)
                    WHERE transaction_id = ?
                    """)) {
                statement.setString(1, status);
                statement.setInt(2, reviewerId);
                statement.setString(3, cleanNotes);
                statement.setInt(4, transactionId);
                if (statement.executeUpdate() != 1) {
                    throw new SQLException("This request no longer exists.");
                }
            }
            ActivityLogDao.log(connection, reviewerId,
                    approve ? "APPROVE_REQUEST" : "REJECT_REQUEST",
                    "BORROW_TRANSACTION", transactionId, "PENDING", status);
            NotificationDao.create(connection, transaction.borrowerId(),
                    approve ? "Request approved" : "Request rejected",
                    transaction.number() + (approve
                            ? " was approved. Wait for the laboratory to release the items."
                            : " was rejected. " + cleanNotes),
                    "DECISION", transactionId);
        });
    }

    /** A borrower may cancel their own pending request; staff may cancel any pending request. */
    public static void cancel(int transactionId, int actorId) throws SQLException {
        Database.inTransaction(connection -> {
            Role role = Authorization.roleOf(connection, actorId);
            LockedTransaction transaction = lockTransaction(connection, transactionId);
            if (transaction.borrowerId() != actorId && !role.isStaff()) {
                throw new SQLException("You can only cancel your own requests.");
            }
            if (transaction.status() != BorrowStatus.PENDING) {
                throw new SQLException("Only pending requests can be cancelled. This one is "
                        + transaction.status().label().toLowerCase(Locale.ROOT) + ".");
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE borrow_transactions SET status = 'CANCELLED' WHERE transaction_id = ?")) {
                statement.setInt(1, transactionId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, actorId, "CANCEL_REQUEST", "BORROW_TRANSACTION",
                    transactionId, "PENDING", "CANCELLED");
            if (transaction.borrowerId() != actorId) {
                NotificationDao.create(connection, transaction.borrowerId(), "Request cancelled",
                        transaction.number() + " was cancelled by the laboratory.",
                        "DECISION", transactionId);
            }
        });
    }

    /**
     * Reinstates an eligible cancelled borrowing request back into the active
     * workflow as a PENDING request. The original transaction id, items and
     * quantities are preserved; no inventory is deducted and no duplicate rows
     * are created. Available stock is revalidated before reinstatement.
     */
    public static void reinstateCancelled(int transactionId, int actorId) throws SQLException {
        Database.inTransaction(connection -> {
            com.chemlab.model.Role role = Authorization.roleOf(connection, actorId);
            LockedTransaction transaction = lockTransaction(connection, transactionId);
            if (!role.isStaff() && transaction.borrowerId() != actorId) {
                throw new SQLException("You can only manage your own borrowing requests.");
            }
            if (transaction.status() != com.chemlab.model.BorrowStatus.CANCELLED) {
                throw new SQLException("Only cancelled requests can be reinstated. This one is "
                        + transaction.status().label().toLowerCase(java.util.Locale.ROOT) + ".");
            }
            // Revalidate available stock for every requested line before reinstating.
            for (TransactionDetail detail : details(connection, transactionId)) {
                if (detail.apparatus()) {
                    LockedApparatus item = lockApparatus(connection, detail.itemId());
                    int units = detail.quantity().intValueExact();
                    if (units > item.available()) {
                        throw new SQLException("Only " + item.available()
                                + " unit(s) of \"" + item.name()
                                + "\" are available now; this request cannot be reinstated.");
                    }
                } else {
                    LockedReagent reagent = lockReagent(connection, detail.itemId());
                    if (detail.quantity().compareTo(reagent.quantity()) > 0) {
                        throw new SQLException("Only " + text(reagent.quantity()) + " "
                                + reagent.unit() + " of \"" + reagent.name()
                                + "\" is available now; this request cannot be reinstated.");
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE borrow_transactions
                    SET status = 'PENDING', is_deleted = FALSE, is_archived = FALSE,
                        deleted_at = NULL, deleted_by = NULL,
                        reviewed_by = NULL, reviewed_at = NULL
                    WHERE transaction_id = ?
                    """)) {
                statement.setInt(1, transactionId);
                if (statement.executeUpdate() != 1) {
                    throw new SQLException("This borrowing transaction no longer exists.");
                }
            }
            ActivityLogDao.log(connection, actorId, "REINSTATE_CANCELLED_REQUEST",
                    "BORROW_TRANSACTION", transactionId, "CANCELLED", "PENDING");
        });
    }

    // ------------------------------------------------------------------
    // Soft delete / archive
    // ------------------------------------------------------------------

    /** Archives (soft-deletes) or restores a borrowing transaction. Inventory is untouched. */
    public static void setArchived(int transactionId, boolean archived, int actorId)
            throws SQLException {
        archive(transactionId, archived, actorId);
    }

    public static void archiveReadyToRelease(int transactionId, boolean archived, int actorId)
            throws SQLException {
        setArchived(transactionId, archived, actorId);
    }

    public static void restoreReadyToRelease(int transactionId, int actorId) throws SQLException {
        restore(transactionId, actorId);
    }

    public static void archive(int transactionId, boolean archived, int actorId)
            throws SQLException {
        softDelete(transactionId, archived, actorId);
    }

    public static void restore(int transactionId, int actorId) throws SQLException {
        softDelete(transactionId, false, actorId);
    }

    public static void softDelete(int transactionId, boolean archived, int actorId)
            throws SQLException {
        Database.inTransaction(connection -> {
            com.chemlab.model.Role role = Authorization.roleOf(connection, actorId);
            LockedTransaction transaction = lockTransaction(connection, transactionId);
            if (!role.isStaff() && transaction.borrowerId() != actorId) {
                throw new SQLException("You can only manage your own borrowing requests.");
            }
            if (archived && !(transaction.status().isFinal()
                    || transaction.status() == com.chemlab.model.BorrowStatus.APPROVED)) {
                throw new SQLException("Only approved, completed, rejected or cancelled requests "
                        + "can be archived. This request is still "
                        + transaction.status().label().toLowerCase(java.util.Locale.ROOT) + ".");
            }
            if (archived && transaction.status() == com.chemlab.model.BorrowStatus.APPROVED
                    && !role.isStaff()) {
                throw new SQLException("Only laboratory staff can archive a ready-to-release request.");
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE borrow_transactions
                    SET is_deleted = ?, is_archived = ?,
                        deleted_at = ?, deleted_by = ?
                    WHERE transaction_id = ?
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
                statement.setInt(5, transactionId);
                if (statement.executeUpdate() != 1) {
                    throw new SQLException("This borrowing transaction no longer exists.");
                }
            }
            ActivityLogDao.log(connection, actorId,
                    archived ? "ARCHIVE_BORROW_TRANSACTION" : "RESTORE_BORROW_TRANSACTION",
                    "BORROW_TRANSACTION", transactionId,
                    archived ? "ACTIVE" : "ARCHIVED",
                    archived ? "ARCHIVED" : "ACTIVE");
        });
    }

    // ------------------------------------------------------------------
    // Release
    // ------------------------------------------------------------------

    /**
     * Releases an approved request: apparatus moves from available to borrowed,
     * reagent stock is dispensed. A reagent-only request becomes RETURNED at once
     * because consumables are not returned.
     */
    public static void release(int transactionId, int actorId, LocalDate expectedReturn)
            throws SQLException {
        LocalDate due = expectedReturn == null ? LocalDate.now().plusDays(7) : expectedReturn;
        if (due.isBefore(LocalDate.now())) {
            throw new SQLException("The expected return date cannot be in the past.");
        }
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            LockedTransaction transaction = lockTransaction(connection, transactionId);
            if (transaction.status() != BorrowStatus.APPROVED) {
                throw new SQLException("Only approved requests can be released. This one is "
                        + transaction.status().label().toLowerCase(Locale.ROOT) + ".");
            }
            if (transaction.borrowerId() == actorId) {
                throw new SQLException("You cannot release items for your own request.");
            }
            List<TransactionDetail> details = details(connection, transactionId);
            if (details.isEmpty()) {
                throw new SQLException("This request has no item lines and cannot be released.");
            }

            boolean hasReturnableApparatus = false;
            StringBuilder summary = new StringBuilder();
            for (TransactionDetail detail : details) {
                if (detail.apparatus()) {
                    releaseApparatus(connection, transaction, detail, actorId);
                    hasReturnableApparatus = true;
                } else {
                    releaseReagent(connection, transaction, detail, actorId);
                }
                if (summary.length() > 0) {
                    summary.append(", ");
                }
                summary.append(detail.name()).append(" ")
                        .append(detail.quantity().stripTrailingZeros().toPlainString());
            }

            String status = hasReturnableApparatus ? "BORROWED" : "RETURNED";
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE borrow_transactions
                    SET status = ?, release_date = NOW(), released_by = ?,
                        expected_return_date = ?
                    WHERE transaction_id = ?
                    """)) {
                statement.setString(1, status);
                statement.setInt(2, actorId);
                statement.setDate(3, Date.valueOf(due));
                statement.setInt(4, transactionId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, actorId, "RELEASE_REQUEST", "BORROW_TRANSACTION",
                    transactionId, "APPROVED", status + " (" + summary + ")");
            NotificationDao.create(connection, transaction.borrowerId(),
                    hasReturnableApparatus ? "Items released" : "Items dispensed",
                    transaction.number() + ": "
                            + (hasReturnableApparatus
                                    ? "the apparatus was released and is due back on " + due + "."
                                    : "the reagents were dispensed. Consumables are not returned."),
                    "RELEASE", transactionId);
        });
    }

    private static void releaseApparatus(Connection connection, LockedTransaction transaction,
                                         TransactionDetail detail, int actorId) throws SQLException {
        requireWholeUnits(detail.quantity(), detail.name());
        LockedApparatus item = lockApparatus(connection, detail.itemId());
        String lockout = apparatusLockout(item);
        if (lockout != null) {
            throw new SQLException(lockout);
        }
        int units = detail.quantity().intValueExact();
        if (units > item.available()) {
            throw new SQLException("Only " + item.available() + " unit(s) of \"" + item.name()
                    + "\" are available now; the request cannot be released in full.");
        }
        int availableAfter = item.available() - units;
        int borrowedAfter = item.borrowed() + units;
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE apparatus_items
                SET available_quantity = ?, borrowed_quantity = ?
                WHERE item_id = ?
                """)) {
            statement.setInt(1, availableAfter);
            statement.setInt(2, borrowedAfter);
            statement.setInt(3, item.id());
            statement.executeUpdate();
        }
        InventoryMovementDao.record(connection, "APPARATUS", item.id(), null, "RELEASED",
                detail.quantity(), BigDecimal.valueOf(item.available()),
                BigDecimal.valueOf(availableAfter), transaction.id(), actorId,
                "Released on " + transaction.number());
    }

    private static void releaseReagent(Connection connection, LockedTransaction transaction,
                                       TransactionDetail detail, int actorId) throws SQLException {
        LockedReagent reagent = lockReagent(connection, detail.itemId());
        String lockout = reagentLockout(reagent);
        if (lockout != null) {
            throw new SQLException(lockout);
        }
        if (detail.quantity().compareTo(reagent.quantity()) > 0) {
            throw new SQLException("Only " + text(reagent.quantity()) + " " + reagent.unit()
                    + " of \"" + reagent.name() + "\" is available now.");
        }
        BigDecimal after = reagent.quantity().subtract(detail.quantity());
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE reagents SET quantity_available = ? WHERE reagent_id = ?")) {
            statement.setBigDecimal(1, after);
            statement.setInt(2, reagent.id());
            statement.executeUpdate();
        }
        InventoryMovementDao.record(connection, "REAGENT", null, reagent.id(), "DISPENSED",
                detail.quantity(), reagent.quantity(), after, transaction.id(), actorId,
                "Dispensed on " + transaction.number());
    }

    // ------------------------------------------------------------------
    // Returns
    // ------------------------------------------------------------------

    /**
     * Records inspected returns. Intact and chipped units return to available stock;
     * broken, condemned, under-repair and missing units stay unavailable and are
     * written to the damage ledger. {@code returns} stays the authoritative ledger and
     * {@code transaction_details.quantity_returned} is updated in the same transaction.
     */
    public static void processReturn(int transactionId, int actorId, List<ReturnLine> lines)
            throws SQLException {
        if (lines == null || lines.isEmpty()) {
            throw new SQLException("Enter the returned quantities first.");
        }
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            LockedTransaction transaction = lockTransaction(connection, transactionId);
            if (!transaction.status().isActive()) {
                throw new SQLException("Only released items can be returned. This transaction is "
                        + transaction.status().label().toLowerCase(Locale.ROOT) + ".");
            }
            if (FineDao.hasUnpaidOverdueFineForTransaction(connection, transactionId)) {
                throw new SQLException("This overdue item cannot be processed while its "
                        + "overdue fine remains unpaid. Settle the fine in full first.");
            }

            int processed = 0;
            BigDecimal unitsReturned = ZERO;
            boolean[] hasDamage = {false};
            for (ReturnLine line : lines) {
                if (line == null || line.safeQuantity().signum() <= 0) {
                    continue;
                }
                if (line.condition() == null) {
                    throw new SQLException("Choose the condition of every returned line.");
                }
                LockedDetail detail = lockDetail(connection, transactionId, line.detailId());
                if (!"APPARATUS".equals(detail.itemType())) {
                    throw new SQLException("\"" + detail.name()
                            + "\" is a consumable reagent and is not returned.");
                }
                requireWholeUnits(line.safeQuantity(), detail.name());
                if (line.safeQuantity().compareTo(detail.outstanding()) > 0) {
                    throw new SQLException("Only " + text(detail.outstanding())
                            + " unit(s) of \"" + detail.name() + "\" are outstanding.");
                }
                int units = line.safeQuantity().intValueExact();
                unitsReturned = unitsReturned.add(line.safeQuantity());
                processed++;

                if (!line.condition().restorable()) {
                    hasDamage[0] = true;
                }
                recordReturnLine(connection, transaction, detail, line, units, actorId);
            }
            if (processed == 0) {
                throw new SQLException("Enter at least one returned quantity.");
            }

            BigDecimal remaining = outstandingUnits(connection, transactionId);
            String status = remaining.signum() == 0 ? "RETURNED" : "PARTIALLY_RETURNED";
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE borrow_transactions SET status = ? WHERE transaction_id = ?")) {
                statement.setString(1, status);
                statement.setInt(2, transactionId);
                statement.executeUpdate();
            }
            FineDao.createOverdueFineIfNeeded(connection, transactionId, transaction.borrowerId(),
                    transaction.expectedReturnDate(), LocalDate.now(), actorId);
            ActivityLogDao.log(connection, actorId, "PROCESS_RETURN", "BORROW_TRANSACTION",
                    transactionId, transaction.status().name(),
                    status + " (" + text(unitsReturned) + " unit(s) returned)");
            NotificationDao.create(connection, transaction.borrowerId(),
                    remaining.signum() == 0 ? "All items returned" : "Partial return recorded",
                    transaction.number() + ": " + text(unitsReturned) + " unit(s) were returned."
                            + (remaining.signum() == 0
                                    ? " The transaction is now closed."
                                    : " " + text(remaining) + " apparatus unit(s) are still outstanding.")
                            + (hasDamage[0]
                                    ? " Some items were damaged or missing; the laboratory will follow up."
                                    : ""),
                    "RETURN", transactionId);
        });
    }

    private static void recordReturnLine(Connection connection, LockedTransaction transaction,
                                         LockedDetail detail, ReturnLine line, int units,
                                         int actorId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE transaction_details
                SET quantity_returned = quantity_returned + ?, condition_on_return = ?
                WHERE detail_id = ?
                """)) {
            statement.setBigDecimal(1, line.safeQuantity());
            statement.setString(2, line.condition().name());
            statement.setInt(3, detail.detailId());
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO returns
                    (transaction_id, detail_id, returned_quantity, condition_on_return,
                     processed_by, remarks)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            statement.setInt(1, transaction.id());
            statement.setInt(2, detail.detailId());
            statement.setBigDecimal(3, line.safeQuantity());
            statement.setString(4, line.condition().name());
            statement.setInt(5, actorId);
            if (line.remarks() == null || line.remarks().isBlank()) {
                statement.setNull(6, Types.VARCHAR);
            } else {
                statement.setString(6, line.remarks().trim());
            }
            statement.executeUpdate();
        }

        LockedApparatus item = lockApparatus(connection, detail.itemId());
        int borrowedAfter = Math.max(0, item.borrowed() - units);
        int availableAfter = item.available();
        if (line.condition().restorable()) {
            availableAfter = item.available() + units;
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE apparatus_items
                SET available_quantity = ?, borrowed_quantity = ?
                WHERE item_id = ?
                """)) {
            statement.setInt(1, availableAfter);
            statement.setInt(2, borrowedAfter);
            statement.setInt(3, item.id());
            statement.executeUpdate();
        }

        BigDecimal previous = BigDecimal.valueOf(item.available());
        BigDecimal after = BigDecimal.valueOf(availableAfter);
        if (line.condition() == ReturnCondition.INTACT) {
            InventoryMovementDao.record(connection, "APPARATUS", item.id(), null, "RETURNED",
                    line.safeQuantity(), previous, after, transaction.id(), actorId,
                    "Returned intact on " + transaction.number());
        } else {
            String damageType = switch (line.condition()) {
                case MISSING -> "MISSING";
                case CHIPPED_CRACKED -> "CHIPPED_CRACKED";
                default -> "BROKEN";
            };
            String notes = "Returned as " + line.condition().label()
                    + (line.remarks() == null || line.remarks().isBlank()
                            ? "" : " - " + line.remarks().trim());
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO damage_reports
                        (transaction_id, detail_id, apparatus_item_id, quantity,
                         damage_type, notes, reported_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """)) {
                statement.setInt(1, transaction.id());
                statement.setInt(2, detail.detailId());
                statement.setInt(3, item.id());
                statement.setInt(4, units);
                statement.setString(5, damageType);
                statement.setString(6, notes.length() > 255 ? notes.substring(0, 255) : notes);
                statement.setInt(7, actorId);
                statement.executeUpdate();
            }
            InventoryMovementDao.record(connection, "APPARATUS", item.id(), null,
                    line.condition() == ReturnCondition.MISSING ? "MISSING" : "DAMAGED",
                    line.safeQuantity(), previous, after, transaction.id(), actorId,
                    notes.length() > 255 ? notes.substring(0, 255) : notes);
        }
    }

    // ------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------

    public static List<BorrowTransaction> listForBorrower(int borrowerId) throws SQLException {
        return listForBorrower(borrowerId, false);
    }

    public static List<BorrowTransaction> listForBorrower(int borrowerId, boolean includeArchived)
            throws SQLException {
        StringBuilder sql = new StringBuilder(TX_COLUMNS)
                .append(" WHERE t.borrower_id = ?");
        if (!includeArchived) {
            sql.append(" AND COALESCE(t.is_deleted, FALSE) = FALSE"
                    + " AND COALESCE(t.is_archived, FALSE) = FALSE");
        } else {
            sql.append(" AND COALESCE(t.is_archived, FALSE) = TRUE");
        }
        sql.append(" ORDER BY t.transaction_id DESC LIMIT ").append(OPEN_LOAN_LIMIT);
        return transactions(sql.toString(), borrowerId);
    }

    public static List<BorrowTransaction> pending() throws SQLException {
        return pending(false);
    }

    public static List<BorrowTransaction> pending(boolean includeArchived) throws SQLException {
        return byStatus(includeArchived, "PENDING");
    }

    public static List<BorrowTransaction> approved() throws SQLException {
        return approved(false);
    }

    public static List<BorrowTransaction> approved(boolean includeArchived) throws SQLException {
        return byStatus(includeArchived, "APPROVED");
    }

    public static List<BorrowTransaction> readyToRelease() throws SQLException {
        return approved(false);
    }

    public static List<BorrowTransaction> readyToRelease(boolean includeArchived) throws SQLException {
        return approved(includeArchived);
    }

    public static List<BorrowTransaction> activeLoans() throws SQLException {
        return activeLoans(false);
    }

    public static List<BorrowTransaction> activeLoans(boolean includeArchived) throws SQLException {
        return byStatus(includeArchived, "BORROWED", "PARTIALLY_RETURNED");
    }

    /** Released transactions past their expected return date. Never includes closed rows. */
    public static List<BorrowTransaction> overdue(String search) throws SQLException {
        return overdue(search, false);
    }

    public static List<BorrowTransaction> overdue(String search, boolean includeArchived)
            throws SQLException {
        StringBuilder sql = new StringBuilder(TX_COLUMNS).append("""
                 WHERE t.status IN ('BORROWED', 'PARTIALLY_RETURNED')
                   AND t.expected_return_date IS NOT NULL
                   AND t.expected_return_date < CURDATE()
                """);
        if (!includeArchived) {
            sql.append(" AND COALESCE(t.is_deleted, FALSE) = FALSE"
                    + " AND COALESCE(t.is_archived, FALSE) = FALSE");
        } else {
            sql.append(" AND COALESCE(t.is_archived, FALSE) = TRUE");
        }
        boolean filtered = search != null && !search.isBlank();
        if (filtered) {
            sql.append(" AND (b.full_name LIKE ? ESCAPE '!'"
                    + " OR t.transaction_no LIKE ? ESCAPE '!')");
        }
        sql.append(" ORDER BY t.expected_return_date, t.transaction_id");
        if (!filtered) {
            return transactions(sql.toString());
        }
        String pattern = com.chemlab.db.Sql.likePattern(search);
        return transactions(sql.toString(), pattern, pattern);
    }

    /** All lines of one transaction, for the details tables. */
    public static List<TransactionDetail> details(int transactionId) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            return details(connection, transactionId);
        }
    }

    private static List<TransactionDetail> details(Connection connection, int transactionId)
            throws SQLException {
        String sql = """
                SELECT d.detail_id, d.transaction_id, t.transaction_no, d.item_type,
                       COALESCE(d.apparatus_item_id, d.reagent_id) AS item_id,
                       COALESCE(a.name, r.name, 'Unknown item') AS item_name,
                       d.quantity, d.quantity_returned, r.unit AS unit,
                       d.condition_on_return
                FROM transaction_details d
                JOIN borrow_transactions t ON t.transaction_id = d.transaction_id
                LEFT JOIN apparatus_items a ON a.item_id = d.apparatus_item_id
                LEFT JOIN reagents r ON r.reagent_id = d.reagent_id
                WHERE d.transaction_id = ?
                ORDER BY d.item_type, item_name
                """;
        List<TransactionDetail> details = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, transactionId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    details.add(new TransactionDetail(
                            rows.getInt("detail_id"),
                            rows.getInt("transaction_id"),
                            rows.getString("transaction_no"),
                            rows.getString("item_type"),
                            rows.getInt("item_id"),
                            rows.getString("item_name"),
                            rows.getBigDecimal("quantity"),
                            rows.getBigDecimal("quantity_returned"),
                            rows.getString("unit"),
                            rows.getString("condition_on_return")));
                }
            }
        }
        return details;
    }

    /** Apparatus lines still with the borrower, across all their open loans. */
    public static List<TransactionDetail> outstandingForBorrower(int borrowerId) throws SQLException {
        String sql = """
                SELECT d.detail_id, d.transaction_id, t.transaction_no, d.item_type,
                       d.apparatus_item_id AS item_id, a.name AS item_name,
                       d.quantity, d.quantity_returned, NULL AS unit, d.condition_on_return
                FROM transaction_details d
                JOIN borrow_transactions t ON t.transaction_id = d.transaction_id
                LEFT JOIN apparatus_items a ON a.item_id = d.apparatus_item_id
                WHERE t.borrower_id = ?
                  AND d.item_type = 'APPARATUS'
                  AND d.quantity > d.quantity_returned
                  AND t.status IN ('BORROWED', 'PARTIALLY_RETURNED')
                  AND COALESCE(t.is_deleted, FALSE) = FALSE
                  AND COALESCE(t.is_archived, FALSE) = FALSE
                ORDER BY t.expected_return_date, a.name
                """;
        List<TransactionDetail> details = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, borrowerId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    details.add(new TransactionDetail(
                            rows.getInt("detail_id"),
                            rows.getInt("transaction_id"),
                            rows.getString("transaction_no"),
                            rows.getString("item_type"),
                            rows.getInt("item_id"),
                            rows.getString("item_name"),
                            rows.getBigDecimal("quantity"),
                            rows.getBigDecimal("quantity_returned"),
                            rows.getString("unit"),
                            rows.getString("condition_on_return")));
                }
            }
        }
        return details;
    }

    /**
     * Clearance follows the live records: unreturned apparatus, overdue loans,
     * unresolved damage reports and requests that have not been released yet.
     */
    public static ClearanceSummary clearance(int userId) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            String borrowerName;
            String borrowerIdNumber;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT full_name, id_number FROM users WHERE user_id = ?")) {
                statement.setInt(1, userId);
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        throw new SQLException("That borrower account no longer exists.");
                    }
                    borrowerName = rows.getString("full_name");
                    borrowerIdNumber = rows.getString("id_number");
                }
            }

            BigDecimal outstandingUnits = ZERO;
            int outstandingLoans = 0;
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT COALESCE(SUM(d.quantity - d.quantity_returned), 0) AS units,
                           COUNT(DISTINCT t.transaction_id) AS loans
                    FROM transaction_details d
                    JOIN borrow_transactions t ON t.transaction_id = d.transaction_id
                    WHERE t.borrower_id = ?
                      AND d.item_type = 'APPARATUS'
                      AND d.quantity > d.quantity_returned
                      AND t.status IN ('BORROWED', 'PARTIALLY_RETURNED')
                      AND COALESCE(t.is_deleted, FALSE) = FALSE
                      AND COALESCE(t.is_archived, FALSE) = FALSE
                    """)) {
                statement.setInt(1, userId);
                try (ResultSet rows = statement.executeQuery()) {
                    if (rows.next()) {
                        BigDecimal units = rows.getBigDecimal("units");
                        if (units != null) {
                            outstandingUnits = units;
                        }
                        outstandingLoans = rows.getInt("loans");
                    }
                }
            }

            int overdue = count(connection, """
                    SELECT COUNT(*) FROM borrow_transactions
                    WHERE borrower_id = ?
                      AND status IN ('BORROWED', 'PARTIALLY_RETURNED')
                      AND expected_return_date IS NOT NULL
                      AND expected_return_date < CURDATE()
                      AND COALESCE(is_deleted, FALSE) = FALSE
                      AND COALESCE(is_archived, FALSE) = FALSE
                    """, userId);

            int unresolvedDamage = DamageReportDao.unsettledForBorrower(connection, userId);

            FineDao.Outstanding fines = FineDao.outstanding(connection, userId);

            int unprocessed = count(connection, """
                    SELECT COUNT(*) FROM borrow_transactions
                    WHERE borrower_id = ? AND status IN ('PENDING', 'APPROVED')
                      AND COALESCE(is_deleted, FALSE) = FALSE
                      AND COALESCE(is_archived, FALSE) = FALSE
                    """, userId);

            List<String> reasons = new ArrayList<>();
            if (outstandingUnits.signum() > 0) {
                reasons.add(text(outstandingUnits) + " apparatus unit(s) across "
                        + outstandingLoans
                        + " borrowing transaction(s) have not been returned.");
            }
            if (overdue > 0) {
                reasons.add(overdue + " borrowing transaction(s) are overdue.");
            }
            if (unresolvedDamage > 0) {
                reasons.add(unresolvedDamage
                        + " damage or missing-item report(s) are still awaiting settlement.");
            }
            if (fines.overdueCount() > 0) {
                reasons.add(fines.overdueCount() + " overdue fine(s) with PHP "
                        + money(fines.overdueBalance()) + " remaining.");
            }
            if (fines.damageCount() > 0) {
                reasons.add(fines.damageCount() + " damaged or broken apparatus fine(s) with PHP "
                        + money(fines.damageBalance()) + " remaining.");
            }
            if (unprocessed > 0) {
                reasons.add(unprocessed + " borrowing request(s) have not been released yet.");
            }

            return new ClearanceSummary(userId, borrowerName, borrowerIdNumber,
                    outstandingUnits.intValue(), outstandingLoans, overdue,
                    unresolvedDamage, fines.overdueCount(), money(fines.overdueBalance()),
                    fines.damageCount(), money(fines.damageBalance()), unprocessed, reasons);
        }
    }

    /** Sends the borrower an overdue reminder and records who sent it. */
    public static void sendOverdueReminder(int transactionId, int actorId) throws SQLException {
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            LockedTransaction transaction = lockTransaction(connection, transactionId);
            if (!transaction.status().isActive()) {
                throw new SQLException("Only released transactions can receive an overdue reminder.");
            }
            BigDecimal outstanding = outstandingUnits(connection, transactionId);
            NotificationDao.create(connection, transaction.borrowerId(), "Overdue reminder",
                    transaction.number() + " is past its expected return date. "
                            + text(outstanding) + " apparatus unit(s) are still outstanding.",
                    "OVERDUE", transactionId);
            ActivityLogDao.log(connection, actorId, "SEND_OVERDUE_REMINDER",
                    "BORROW_TRANSACTION", transactionId, null, transaction.number());
        });
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private record LockedTransaction(int id, String number, int borrowerId, BorrowStatus status,
                                     LocalDate expectedReturnDate) {
    }

    private record LockedApparatus(int id, String name, ApparatusCondition condition, int total,
                                   int available, int borrowed, boolean archived) {
    }

    private record LockedReagent(int id, String name, String unit, BigDecimal quantity,
                                 LocalDate expiration, boolean contaminated, boolean archived) {
    }

    private record LockedDetail(int detailId, String itemType, int itemId, BigDecimal quantity,
                                BigDecimal returned, String name) {
        BigDecimal outstanding() {
            BigDecimal remaining = quantity.subtract(returned);
            return remaining.signum() < 0 ? ZERO : remaining;
        }
    }

    private static LockedTransaction lockTransaction(Connection connection, int transactionId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT transaction_id, transaction_no, borrower_id, status,
                       expected_return_date
                FROM borrow_transactions
                WHERE transaction_id = ?
                FOR UPDATE
                """)) {
            statement.setInt(1, transactionId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("This borrowing transaction no longer exists.");
                }
                Date due = rows.getDate("expected_return_date");
                return new LockedTransaction(rows.getInt("transaction_id"),
                        rows.getString("transaction_no"), rows.getInt("borrower_id"),
                        BorrowStatus.valueOf(rows.getString("status")),
                        due == null ? null : due.toLocalDate());
            }
        }
    }

    private static LockedApparatus lockApparatus(Connection connection, int itemId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT item_id, name, condition_status, total_quantity,
                       available_quantity, borrowed_quantity, is_archived
                FROM apparatus_items
                WHERE item_id = ?
                FOR UPDATE
                """)) {
            statement.setInt(1, itemId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("This apparatus record no longer exists.");
                }
                return new LockedApparatus(rows.getInt("item_id"), rows.getString("name"),
                        ApparatusCondition.valueOf(rows.getString("condition_status")),
                        rows.getInt("total_quantity"), rows.getInt("available_quantity"),
                        rows.getInt("borrowed_quantity"), rows.getBoolean("is_archived"));
            }
        }
    }

    private static LockedReagent lockReagent(Connection connection, int reagentId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT reagent_id, name, unit, quantity_available, expiration_date,
                       is_contaminated, is_archived
                FROM reagents
                WHERE reagent_id = ?
                FOR UPDATE
                """)) {
            statement.setInt(1, reagentId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("This reagent record no longer exists.");
                }
                Date expiration = rows.getDate("expiration_date");
                return new LockedReagent(rows.getInt("reagent_id"), rows.getString("name"),
                        rows.getString("unit"), rows.getBigDecimal("quantity_available"),
                        expiration == null ? null : expiration.toLocalDate(),
                        rows.getBoolean("is_contaminated"), rows.getBoolean("is_archived"));
            }
        }
    }

    private static LockedDetail lockDetail(Connection connection, int transactionId, int detailId)
            throws SQLException {
        String itemType;
        int itemId;
        BigDecimal quantity;
        BigDecimal returned;
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT detail_id, item_type, apparatus_item_id, reagent_id, quantity,
                       quantity_returned
                FROM transaction_details
                WHERE detail_id = ? AND transaction_id = ?
                FOR UPDATE
                """)) {
            statement.setInt(1, detailId);
            statement.setInt(2, transactionId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("That item line does not belong to this transaction.");
                }
                itemType = rows.getString("item_type");
                itemId = rows.getObject("apparatus_item_id") == null
                        ? rows.getInt("reagent_id") : rows.getInt("apparatus_item_id");
                quantity = rows.getBigDecimal("quantity");
                returned = rows.getBigDecimal("quantity_returned");
            }
        }
        return new LockedDetail(detailId, itemType, itemId, quantity, returned,
                itemName(connection, itemType, itemId));
    }

    private static String itemName(Connection connection, String itemType, int itemId)
            throws SQLException {
        String sql = "APPARATUS".equals(itemType)
                ? "SELECT name FROM apparatus_items WHERE item_id = ?"
                : "SELECT name FROM reagents WHERE reagent_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, itemId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getString(1) : "Unknown item";
            }
        }
    }

    private static BigDecimal outstandingUnits(Connection connection, int transactionId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COALESCE(SUM(quantity - quantity_returned), 0) AS outstanding
                FROM transaction_details
                WHERE transaction_id = ? AND item_type = 'APPARATUS'
                """)) {
            statement.setInt(1, transactionId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getBigDecimal("outstanding") : ZERO;
            }
        }
    }

    private static String userName(Connection connection, int userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT full_name FROM users WHERE user_id = ?")) {
            statement.setInt(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getString(1) : "A borrower";
            }
        }
    }

    private static String transactionNumber(Connection connection, int transactionId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT transaction_no FROM borrow_transactions WHERE transaction_id = ?")) {
            statement.setInt(1, transactionId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getString(1) : "request";
            }
        }
    }

    private static int count(Connection connection, String sql, int userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getInt(1) : 0;
            }
        }
    }

    private static List<BorrowTransaction> byStatus(String... statuses) throws SQLException {
        return byStatus(false, statuses);
    }

    private static List<BorrowTransaction> byStatus(boolean includeArchived, String... statuses)
            throws SQLException {
        StringBuilder sql = new StringBuilder(TX_COLUMNS).append(" WHERE t.status IN (");
        for (int i = 0; i < statuses.length; i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append('?');
        }
        sql.append(")");
        if (!includeArchived) {
            sql.append(" AND COALESCE(t.is_deleted, FALSE) = FALSE"
                    + " AND COALESCE(t.is_archived, FALSE) = FALSE");
        } else {
            sql.append(" AND COALESCE(t.is_archived, FALSE) = TRUE");
        }
        sql.append(" ORDER BY t.requested_at, t.transaction_id");
        return transactions(sql.toString(), (Object[]) statuses);
    }

    private static List<BorrowTransaction> transactions(String sql, Object... parameters)
            throws SQLException {
        List<BorrowTransaction> transactions = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    transactions.add(mapTransaction(rows));
                }
            }
        }
        return transactions;
    }

    private static BorrowTransaction mapTransaction(ResultSet rows) throws SQLException {
        Date expected = rows.getDate("expected_return_date");
        return new BorrowTransaction(
                rows.getInt("transaction_id"),
                rows.getString("transaction_no"),
                rows.getInt("borrower_id"),
                rows.getString("borrower_name"),
                rows.getString("borrower_contact_number"),
                rows.getString("borrower_id_number"),
                BorrowStatus.valueOf(rows.getString("status")),
                local(rows.getTimestamp("requested_at")),
                rows.getString("reviewer_name"),
                local(rows.getTimestamp("reviewed_at")),
                rows.getString("releaser_name"),
                local(rows.getTimestamp("release_date")),
                expected == null ? null : expected.toLocalDate(),
                rows.getString("remarks"),
                rows.getInt("line_count"),
                rows.getBigDecimal("outstanding_units"));
    }

    private static LocalDateTime local(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toLocalDateTime();
    }

    private static String apparatusLockout(LockedApparatus item) {
        if (item.archived()) {
            return "\"" + item.name() + "\" is archived and cannot be borrowed.";
        }
        if (item.condition() != null && !item.condition().isUsable()) {
            return "\"" + item.name() + "\" is "
                    + item.condition().label().toLowerCase(Locale.ROOT)
                    + " and cannot be borrowed.";
        }
        if (item.available() <= 0) {
            return "No units of \"" + item.name() + "\" are available right now.";
        }
        return null;
    }

    private static String reagentLockout(LockedReagent reagent) {
        if (reagent.archived()) {
            return "\"" + reagent.name() + "\" is archived and cannot be dispensed.";
        }
        if (reagent.contaminated()) {
            return "Contaminated reagent \"" + reagent.name() + "\" cannot be dispensed.";
        }
        if (reagent.quantity() == null || reagent.quantity().signum() <= 0) {
            return "The container of \"" + reagent.name() + "\" is empty.";
        }
        if (reagent.expiration() != null && reagent.expiration().isBefore(LocalDate.now())) {
            return "Expired reagent \"" + reagent.name() + "\" cannot be dispensed.";
        }
        return null;
    }

    private static void requireWholeUnits(BigDecimal quantity, String name) throws SQLException {
        if (quantity == null || quantity.signum() <= 0) {
            throw new SQLException("Quantities must be greater than zero.");
        }
        if (quantity.stripTrailingZeros().scale() > 0) {
            throw new SQLException("Apparatus quantities must be whole units (item: "
                    + name + ").");
        }
    }

    private static String text(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }
}
