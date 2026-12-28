package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.db.Sql;
import com.chemlab.model.Fine;
import com.chemlab.model.FinePayment;
import com.chemlab.model.FineSettings;
import com.chemlab.model.FineStatus;
import com.chemlab.model.FineType;
import com.chemlab.model.PaymentMethod;
import com.chemlab.security.Authorization;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fines, damage assessments and settlement payments. Amounts are Philippine
 * pesos and every mutation is authorised and logged inside one transaction.
 */
public final class FineDao {

    private static final String FINE_COLUMNS = """
            SELECT f.fine_id, f.borrower_id, u.full_name AS borrower_name,
                   u.id_number AS borrower_id_number, f.item_name, f.transaction_id,
                   t.transaction_no, f.fine_type, f.description, f.amount, f.amount_paid,
                   f.status, f.issued_at, COALESCE(a.full_name, '') AS assessed_by,
                   f.damage_report_id, f.waiver_reason, f.payment_deadline, f.is_archived
            FROM fines f
            JOIN users u ON u.user_id = f.borrower_id
            LEFT JOIN borrow_transactions t ON t.transaction_id = f.transaction_id
            LEFT JOIN users a ON a.user_id = f.assessed_by
            """;

    private static final String PAYMENT_COLUMNS = """
            SELECT p.payment_id, p.fine_id, u.full_name AS borrower_name,
                   f.item_name, f.fine_type, p.amount, p.method, p.payment_date,
                   p.reference_no, p.balance_after, r.full_name AS received_by,
                   p.remarks, p.recorded_at
            FROM fine_payments p
            JOIN fines f ON f.fine_id = p.fine_id
            JOIN users u ON u.user_id = f.borrower_id
            JOIN users r ON r.user_id = p.received_by
            """;

    private FineDao() {
    }

    // ------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------

    public static List<Fine> list(String search, FineType type, FineStatus status,
                                  Integer borrowerId) throws SQLException {
        return list(search, type, status, borrowerId, false);
    }

    public static List<Fine> list(String search, FineType type, FineStatus status,
                                  Integer borrowerId, boolean includeArchived) throws SQLException {
        StringBuilder sql = new StringBuilder(FINE_COLUMNS).append(" WHERE 1 = 1");
        List<Object> parameters = new ArrayList<>();
        if (borrowerId != null) {
            sql.append(" AND f.borrower_id = ?");
            parameters.add(borrowerId);
        }
        if (type != null) {
            sql.append(" AND f.fine_type = ?");
            parameters.add(type.name());
        }
        if (status != null) {
            sql.append(" AND f.status = ?");
            parameters.add(status.name());
        }
        if (search != null && !search.isBlank()) {
            sql.append(" AND (u.full_name LIKE ? ESCAPE '!'"
                    + " OR u.id_number LIKE ? ESCAPE '!'"
                    + " OR f.item_name LIKE ? ESCAPE '!'"
                    + " OR t.transaction_no LIKE ? ESCAPE '!'"
                    + " OR f.description LIKE ? ESCAPE '!')");
            String pattern = Sql.likePattern(search);
            for (int i = 0; i < 5; i++) {
                parameters.add(pattern);
            }
        }
        if (!includeArchived) {
            sql.append(" AND COALESCE(f.is_archived, FALSE) = FALSE");
        } else {
            sql.append(" AND COALESCE(f.is_archived, FALSE) = TRUE");
        }
        sql.append(" ORDER BY f.issued_at DESC, f.fine_id DESC");
        try (Connection connection = Database.getConnection()) {
            return fines(connection, sql.toString(), parameters.toArray());
        }
    }

    public static List<Fine> forBorrower(int borrowerId) throws SQLException {
        return list(null, null, null, borrowerId);
    }

    public static Fine find(int fineId) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            List<Fine> matches = fines(connection,
                    FINE_COLUMNS + " WHERE f.fine_id = ?", fineId);
            return matches.isEmpty() ? null : matches.get(0);
        }
    }

    private static List<Fine> fines(Connection connection, String sql, Object... parameters)
            throws SQLException {
        List<Fine> result = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    result.add(readFine(rows));
                }
            }
        }
        return result;
    }

    private static Fine readFine(ResultSet rows) throws SQLException {
        Integer transactionId = rows.getObject("transaction_id") == null
                ? null : rows.getInt("transaction_id");
        Integer damageReportId = rows.getObject("damage_report_id") == null
                ? null : rows.getInt("damage_report_id");
        Timestamp issued = rows.getTimestamp("issued_at");
        return new Fine(
                rows.getInt("fine_id"),
                rows.getInt("borrower_id"),
                rows.getString("borrower_name"),
                rows.getString("borrower_id_number"),
                rows.getString("item_name"),
                transactionId,
                rows.getString("transaction_no"),
                FineType.valueOf(rows.getString("fine_type")),
                rows.getString("description"),
                rows.getBigDecimal("amount"),
                rows.getBigDecimal("amount_paid"),
                FineStatus.valueOf(rows.getString("status")),
                issued == null ? null : issued.toLocalDateTime(),
                rows.getString("assessed_by"),
                damageReportId,
                rows.getString("waiver_reason"),
                rows.getDate("payment_deadline") == null ? null : rows.getDate("payment_deadline").toLocalDate(),
                rows.getBoolean("is_archived"));
    }

    public static FineSettings settings() throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT s.overdue_rate_per_day, s.updated_at,
                            COALESCE(u.full_name, 'System') AS updated_by
                     FROM fine_settings s
                     LEFT JOIN users u ON u.user_id = s.updated_by
                     WHERE s.setting_id = 1
                     """);
             ResultSet rows = statement.executeQuery()) {
            if (!rows.next()) {
                return new FineSettings(new BigDecimal("20.00"), "System", null);
            }
            Timestamp updated = rows.getTimestamp("updated_at");
            return new FineSettings(rows.getBigDecimal("overdue_rate_per_day"),
                    rows.getString("updated_by"),
                    updated == null ? null : updated.toLocalDateTime());
        }
    }

    public static List<FinePayment> paymentsForBorrower(int borrowerId) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            return payments(connection, PAYMENT_COLUMNS
                    + " WHERE f.borrower_id = ? ORDER BY p.recorded_at DESC, p.payment_id DESC",
                    borrowerId);
        }
    }

    public static List<FinePayment> paymentsForFine(int fineId) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            return payments(connection, PAYMENT_COLUMNS
                    + " WHERE p.fine_id = ? ORDER BY p.recorded_at DESC, p.payment_id DESC",
                    fineId);
        }
    }

    public static List<FinePayment> allPayments() throws SQLException {
        try (Connection connection = Database.getConnection()) {
            return payments(connection, PAYMENT_COLUMNS
                    + " ORDER BY p.recorded_at DESC, p.payment_id DESC");
        }
    }

    private static List<FinePayment> payments(Connection connection, String sql,
                                              Object... parameters) throws SQLException {
        List<FinePayment> result = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    result.add(new FinePayment(
                            rows.getInt("payment_id"),
                            rows.getInt("fine_id"),
                            rows.getString("borrower_name"),
                            rows.getString("item_name"),
                            FineType.valueOf(rows.getString("fine_type")),
                            rows.getBigDecimal("amount"),
                            PaymentMethod.valueOf(rows.getString("method")),
                            rows.getDate("payment_date").toLocalDate(),
                            rows.getString("reference_no"),
                            rows.getBigDecimal("balance_after"),
                            rows.getString("received_by"),
                            rows.getString("remarks"),
                            rows.getTimestamp("recorded_at").toLocalDateTime()));
                }
            }
        }
        return result;
    }

    /** Sum of every remaining balance in the laboratory. */
    public static BigDecimal totalOutstandingBalance() throws SQLException {
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT COALESCE(SUM(amount - amount_paid), 0) FROM fines
                     WHERE status IN ('UNPAID', 'PARTIALLY_PAID')
                     """);
             ResultSet rows = statement.executeQuery()) {
            return rows.next() ? rows.getBigDecimal(1) : BigDecimal.ZERO;
        }
    }

    /** Sum of remaining balances that are not paid or waived. */
    public static BigDecimal outstandingBalance(int borrowerId) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            return outstandingBalance(connection, borrowerId);
        }
    }

    static BigDecimal outstandingBalance(Connection connection, int borrowerId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COALESCE(SUM(amount - amount_paid), 0)
                FROM fines
                WHERE borrower_id = ? AND status IN ('UNPAID', 'PARTIALLY_PAID')
                """)) {
            statement.setInt(1, borrowerId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getBigDecimal(1) : BigDecimal.ZERO;
            }
        }
    }

    static int outstandingCount(Connection connection, int borrowerId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COUNT(*) FROM fines
                WHERE borrower_id = ? AND status IN ('UNPAID', 'PARTIALLY_PAID')
                """)) {
            statement.setInt(1, borrowerId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getInt(1) : 0;
            }
        }
    }

    /** Open balances split by kind, so clearance can name each obligation. */
    record Outstanding(int overdueCount, BigDecimal overdueBalance, int damageCount,
                       BigDecimal damageBalance, int totalCount, BigDecimal totalBalance) {
    }

    static Outstanding outstanding(Connection connection, int borrowerId) throws SQLException {
        int overdueCount = 0;
        int damageCount = 0;
        BigDecimal overdueBalance = BigDecimal.ZERO;
        BigDecimal damageBalance = BigDecimal.ZERO;
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT fine_type, COUNT(*) AS records,
                       COALESCE(SUM(amount - amount_paid), 0) AS balance
                FROM fines
                WHERE borrower_id = ? AND status IN ('UNPAID', 'PARTIALLY_PAID')
                GROUP BY fine_type
                """)) {
            statement.setInt(1, borrowerId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    int records = rows.getInt("records");
                    BigDecimal balance = rows.getBigDecimal("balance");
                    if (FineType.OVERDUE.name().equals(rows.getString("fine_type"))) {
                        overdueCount += records;
                        overdueBalance = overdueBalance.add(balance);
                    } else {
                        damageCount += records;
                        damageBalance = damageBalance.add(balance);
                    }
                }
            }
        }
        return new Outstanding(overdueCount, overdueBalance, damageCount, damageBalance,
                overdueCount + damageCount, overdueBalance.add(damageBalance));
    }

    // ------------------------------------------------------------------
    // Overdue fines
    // ------------------------------------------------------------------

    /**
     * Creates or updates the one overdue fine of a borrowing transaction. Called
     * inside the return transaction, after the return rows have been written, so
     * the fine covers the real number of late days.
     */
    public static void createOverdueFineIfNeeded(Connection connection, int transactionId,
                                                 int borrowerId, LocalDate dueDate,
                                                 LocalDate returnDate, int actorId)
            throws SQLException {
        if (dueDate == null || returnDate == null || !returnDate.isAfter(dueDate)) {
            return;
        }
        BigDecimal rate = rate(connection);
        long days = ChronoUnit.DAYS.between(dueDate, returnDate);
        BigDecimal amount = rate.multiply(BigDecimal.valueOf(days))
                .setScale(2, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) {
            return;
        }
        String description = overdueDescription(days, rate, dueDate, false);
        ExistingOverdue existing = existingOverdue(connection, transactionId);
        if (existing != null) {
            updateOverdueFine(connection, existing, amount, description);
            return;
        }
        int fineId = insertOverdueFine(connection, transactionId, borrowerId, amount,
                description, actorId);
        String number = transactionNumber(connection, transactionId);
        ActivityLogDao.log(connection, actorId, "ISSUE_OVERDUE_FINE", "FINE", fineId,
                null, number + " amount=" + UiMoney.text(amount) + " days=" + days);
        NotificationDao.create(connection, borrowerId, "Overdue fine issued",
                number + ": a " + UiMoney.text(amount) + " overdue fine was added for "
                        + days + " late day(s).", "OVERDUE", transactionId);
    }

    /**
     * Charges every overdue loan that is still with the borrower, so an overdue
     * transaction has a settleable fine before it is returned. Accrued fines grow
     * with the late days and are finalised when the return is processed.
     *
     * @param borrowerId {@code null} to scan every borrower
     * @return how many new fines were issued
     */
    public static int syncOverdueFines(int actorId) throws SQLException {
        return syncOverdueFines(actorId, null);
    }

    public static int syncOverdueFines(int actorId, Integer borrowerId) throws SQLException {
        int[] issued = new int[1];
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            BigDecimal rate = rate(connection);
            record OpenLoan(int transactionId, int borrowerId, LocalDate dueDate) {
            }
            List<OpenLoan> loans = new ArrayList<>();
            String sql = """
                    SELECT t.transaction_id, t.borrower_id, t.expected_return_date
                    FROM borrow_transactions t
                    WHERE t.status IN ('BORROWED', 'PARTIALLY_RETURNED')
                      AND t.expected_return_date IS NOT NULL
                      AND t.expected_return_date < CURDATE()
                      AND COALESCE(t.is_deleted, FALSE) = FALSE
                      AND COALESCE(t.is_archived, FALSE) = FALSE
                    """ + (borrowerId == null ? "" : " AND t.borrower_id = ?")
                    + " ORDER BY t.transaction_id";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                if (borrowerId != null) {
                    statement.setInt(1, borrowerId);
                }
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        loans.add(new OpenLoan(rows.getInt("transaction_id"),
                                rows.getInt("borrower_id"),
                                rows.getDate("expected_return_date").toLocalDate()));
                    }
                }
            }

            LocalDate today = LocalDate.now();
            for (OpenLoan loan : loans) {
                long days = ChronoUnit.DAYS.between(loan.dueDate(), today);
                BigDecimal amount = rate.multiply(BigDecimal.valueOf(days))
                        .setScale(2, RoundingMode.HALF_UP);
                if (amount.signum() <= 0) {
                    continue;
                }
                String description = overdueDescription(days, rate, loan.dueDate(), true);
                ExistingOverdue existing = existingOverdue(connection, loan.transactionId());
                if (existing != null) {
                    updateOverdueFine(connection, existing, amount, description);
                    continue;
                }
                int fineId = insertOverdueFine(connection, loan.transactionId(),
                        loan.borrowerId(), amount, description, null);
                issued[0]++;
                String number = transactionNumber(connection, loan.transactionId());
                ActivityLogDao.log(connection, actorId, "ISSUE_OVERDUE_FINE", "FINE", fineId,
                        null, number + " amount=" + UiMoney.text(amount) + " days=" + days
                                + " (still outstanding)");
                NotificationDao.create(connection, loan.borrowerId(), "Overdue fine issued",
                        number + ": a " + UiMoney.text(amount) + " overdue fine was added for "
                                + days + " late day(s). The item is still outstanding.",
                        "OVERDUE", loan.transactionId());
            }
        });
        return issued[0];
    }

    private record ExistingOverdue(int fineId, BigDecimal amount, BigDecimal amountPaid,
                                   FineStatus status, String description) {
    }

    private static ExistingOverdue existingOverdue(Connection connection, int transactionId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT fine_id, amount, amount_paid, status, description FROM fines
                WHERE transaction_id = ? AND fine_type = 'OVERDUE'
                FOR UPDATE
                """)) {
            statement.setInt(1, transactionId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return null;
                }
                return new ExistingOverdue(rows.getInt("fine_id"),
                        rows.getBigDecimal("amount"), rows.getBigDecimal("amount_paid"),
                        FineStatus.valueOf(rows.getString("status")), rows.getString("description"));
            }
        }
    }

    private static int insertOverdueFine(Connection connection, int transactionId,
                                         int borrowerId, BigDecimal amount, String description,
                                         Integer assessedBy) throws SQLException {
        String items = apparatusNames(connection, transactionId);
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO fines
                    (borrower_id, transaction_id, detail_id, apparatus_item_id,
                     damage_report_id, source_id, fine_type, item_name, description,
                     amount, amount_paid, status, assessed_by)
                VALUES (?, ?, NULL, NULL, NULL, 0, 'OVERDUE', ?, ?, ?, 0, 'UNPAID', ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, borrowerId);
            statement.setInt(2, transactionId);
            statement.setString(3, items);
            statement.setString(4, description);
            statement.setBigDecimal(5, amount);
            if (assessedBy == null) {
                statement.setNull(6, Types.INTEGER);
            } else {
                statement.setInt(6, assessedBy);
            }
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }

    /**
     * Re-prices an accrued overdue fine without losing recorded payments: the fine
     * keeps its payment history and is re-opened when more late days were added
     * after it had been paid. A waived fine is never charged again.
     */
    private static void updateOverdueFine(Connection connection, ExistingOverdue fine,
                                          BigDecimal amount, String description)
            throws SQLException {
        if (fine.status() == FineStatus.WAIVED) {
            return;
        }
        BigDecimal paid = fine.amountPaid() == null ? BigDecimal.ZERO : fine.amountPaid();
        if (amount.compareTo(paid) < 0) {
            amount = paid;
        }
        FineStatus status = paid.compareTo(amount) >= 0 ? FineStatus.PAID
                : paid.signum() > 0 ? FineStatus.PARTIALLY_PAID : FineStatus.UNPAID;
        if (amount.compareTo(fine.amount()) == 0 && status == fine.status()
                && description.equals(fine.description())) {
            return;
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE fines SET amount = ?, description = ?, status = ?
                WHERE fine_id = ?
                """)) {
            statement.setBigDecimal(1, amount);
            statement.setString(2, description);
            statement.setString(3, status.name());
            statement.setInt(4, fine.fineId());
            statement.executeUpdate();
        }
    }

    private static String overdueDescription(long days, BigDecimal rate, LocalDate dueDate,
                                             boolean stillOutstanding) {
        return "Overdue: " + days + " day(s) at PHP " + UiMoney.text(rate)
                + "/day (due " + dueDate + (stillOutstanding ? "; still outstanding" : "") + ").";
    }

    private static BigDecimal rate(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT overdue_rate_per_day FROM fine_settings WHERE setting_id = 1");
             ResultSet rows = statement.executeQuery()) {
            return rows.next() ? rows.getBigDecimal(1) : new BigDecimal("20.00");
        }
    }

    private static String transactionNumber(Connection connection, int transactionId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT transaction_no FROM borrow_transactions WHERE transaction_id = ?")) {
            statement.setInt(1, transactionId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getString(1) : "#" + transactionId;
            }
        }
    }

    private static String apparatusNames(Connection connection, int transactionId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COALESCE(GROUP_CONCAT(DISTINCT a.name SEPARATOR ', '), 'Borrowed apparatus')
                FROM transaction_details d
                LEFT JOIN apparatus_items a ON a.item_id = d.apparatus_item_id
                WHERE d.transaction_id = ? AND d.item_type = 'APPARATUS'
                """)) {
            statement.setInt(1, transactionId);
            try (ResultSet rows = statement.executeQuery()) {
                String names = rows.next() ? rows.getString(1) : null;
                return names == null || names.isBlank() ? "Borrowed apparatus"
                        : truncate(names, 200);
            }
        }
    }

    // ------------------------------------------------------------------
    // Configuration
    // ------------------------------------------------------------------

    public static void updateOverdueRate(BigDecimal newRate, int actorId) throws SQLException {
        if (newRate == null || newRate.signum() < 0) {
            throw new SQLException("The overdue rate cannot be negative.");
        }
        if (newRate.compareTo(new BigDecimal("10000")) > 0) {
            throw new SQLException("The overdue rate is too large.");
        }
        BigDecimal rate = newRate.setScale(2, RoundingMode.HALF_UP);
        Database.inTransaction(connection -> {
            Authorization.requireAdmin(connection, actorId);
            BigDecimal previous = rate(connection);
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE fine_settings
                    SET overdue_rate_per_day = ?, updated_by = ?, updated_at = NOW()
                    WHERE setting_id = 1
                    """)) {
                statement.setBigDecimal(1, rate);
                statement.setInt(2, actorId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, actorId, "UPDATE_FINE_RATE", "FINE_SETTINGS", 1,
                    UiMoney.text(previous), UiMoney.text(rate));
        });
    }

    // ------------------------------------------------------------------
    // Damage assessment
    // ------------------------------------------------------------------

    /** Manager-approved damage penalty; the report itself never creates a charge. */
    public static int assessDamage(int reportId, int managerId, BigDecimal amount,
                                   String reason) throws SQLException {
        if (amount == null || amount.signum() <= 0) {
            throw new SQLException("Enter a penalty amount greater than zero.");
        }
        String cleanReason = requireReason(reason, "Enter the reason for the damage penalty.");
        BigDecimal penalty = amount.setScale(2, RoundingMode.HALF_UP);
        int[] created = new int[1];
        Database.inTransaction(connection -> {
            Authorization.requireAdmin(connection, managerId);
            LockedDamage report = lockDamage(connection, reportId);
            if (report.settled()) {
                throw new SQLException("That damage report has already been assessed or settled.");
            }
            try (PreparedStatement existing = connection.prepareStatement(
                    "SELECT fine_id FROM fines WHERE damage_report_id = ?")) {
                existing.setInt(1, reportId);
                try (ResultSet rows = existing.executeQuery()) {
                    if (rows.next()) {
                        throw new SQLException("A penalty already exists for that damage report.");
                    }
                }
            }
            FineType type = FineType.fromDamage(report.damageType());
            String itemLabel = report.itemName() + " x" + report.quantity();
            String description = cleanReason;
            if (description.length() > 500) {
                description = description.substring(0, 500);
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO fines
                        (borrower_id, transaction_id, detail_id, apparatus_item_id,
                         damage_report_id, source_id, fine_type, item_name, description,
                         amount, amount_paid, status, assessed_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 'UNPAID', ?)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                statement.setInt(1, report.borrowerId());
                statement.setInt(2, report.transactionId());
                if (report.detailId() == null) {
                    statement.setNull(3, Types.INTEGER);
                } else {
                    statement.setInt(3, report.detailId());
                }
                statement.setInt(4, report.apparatusItemId());
                statement.setInt(5, reportId);
                statement.setInt(6, reportId);
                statement.setString(7, type.name());
                statement.setString(8, truncate(itemLabel, 200));
                statement.setString(9, description);
                statement.setBigDecimal(10, penalty);
                statement.setInt(11, managerId);
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    keys.next();
                    created[0] = keys.getInt(1);
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE damage_reports
                    SET is_settled = TRUE, assessed_by = ?, assessed_at = NOW(),
                        assessment_notes = ?
                    WHERE report_id = ?
                    """)) {
                statement.setInt(1, managerId);
                statement.setString(2, truncate(description, 500));
                statement.setInt(3, reportId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, managerId, "ASSESS_DAMAGE_PENALTY", "FINE",
                    created[0], null, "report=" + reportId + " amount="
                            + UiMoney.text(penalty));
            NotificationDao.create(connection, report.borrowerId(), "Damage penalty assessed",
                    report.itemName() + ": a " + UiMoney.text(penalty)
                            + " damage penalty was assessed. " + description,
                    "SYSTEM", report.transactionId());
        });
        return created[0];
    }

    /** Dismisses a damage report without charging the borrower; a reason is required. */
    public static void dismissDamage(int reportId, int managerId, String reason)
            throws SQLException {
        String cleanReason = requireReason(reason, "Enter why the damage report was dismissed.");
        Database.inTransaction(connection -> {
            Authorization.requireAdmin(connection, managerId);
            LockedDamage report = lockDamage(connection, reportId);
            if (report.settled()) {
                throw new SQLException("That damage report has already been assessed or settled.");
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE damage_reports
                    SET is_settled = TRUE, assessed_by = ?, assessed_at = NOW(),
                        assessment_notes = ?
                    WHERE report_id = ?
                    """)) {
                statement.setInt(1, managerId);
                statement.setString(2, truncate("Dismissed: " + cleanReason, 500));
                statement.setInt(3, reportId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, managerId, "DISMISS_DAMAGE_REPORT", "DAMAGE_REPORT",
                    reportId, "is_settled=FALSE", "is_settled=TRUE; " + cleanReason);
        });
    }

    // ------------------------------------------------------------------
    // Payments and waivers
    // ------------------------------------------------------------------

    public static FinePayment settleFine(int fineId, int managerId, BigDecimal amount,
                                         PaymentMethod method, LocalDate paymentDate,
                                         String remarks) throws SQLException {
        BigDecimal payment = amount == null ? BigDecimal.ZERO
                : amount.setScale(2, RoundingMode.HALF_UP);
        if (payment.signum() <= 0) {
            throw new SQLException("Enter a payment amount greater than zero.");
        }
        if (method == null) {
            throw new SQLException("Choose a payment method.");
        }
        LocalDate paidOn = paymentDate == null ? LocalDate.now() : paymentDate;
        if (paidOn.isAfter(LocalDate.now())) {
            throw new SQLException("The payment date cannot be in the future.");
        }
        int[] paymentId = new int[1];
        Database.inTransaction(connection -> {
            Authorization.requireAdmin(connection, managerId);
            LockedFine fine = lockFine(connection, fineId);
            if (fine.status() == FineStatus.WAIVED) {
                throw new SQLException("This fine was waived and cannot receive a payment.");
            }
            BigDecimal remaining = fine.amount().subtract(fine.amountPaid());
            if (remaining.signum() <= 0 || fine.status() == FineStatus.PAID) {
                throw new SQLException("This fine is already fully paid.");
            }
            if (payment.compareTo(remaining) > 0) {
                throw new SQLException("The payment cannot exceed the remaining balance of PHP "
                        + UiMoney.text(remaining) + ".");
            }
            BigDecimal newPaid = fine.amountPaid().add(payment);
            BigDecimal balanceAfter = fine.amount().subtract(newPaid);
            String status = balanceAfter.signum() <= 0
                    ? "PAID" : "PARTIALLY_PAID";
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO fine_payments
                        (fine_id, amount, method, payment_date, reference_no,
                         balance_after, received_by, remarks)
                    VALUES (?, ?, ?, ?, LEFT(REPLACE(UUID(), '-', ''), 40), ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                statement.setInt(1, fineId);
                statement.setBigDecimal(2, payment);
                statement.setString(3, method.name());
                statement.setDate(4, Date.valueOf(paidOn));
                statement.setBigDecimal(5, balanceAfter);
                statement.setInt(6, managerId);
                if (remarks == null || remarks.isBlank()) {
                    statement.setNull(7, Types.VARCHAR);
                } else {
                    statement.setString(7, truncate(remarks.trim(), 500));
                }
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    keys.next();
                    paymentId[0] = keys.getInt(1);
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE fine_payments SET reference_no = ? WHERE payment_id = ?
                    """)) {
                statement.setString(1, "PAY-" + paidOn.toString().replace("-", "")
                        + "-" + String.format(Locale.ROOT, "%04d", paymentId[0]));
                statement.setInt(2, paymentId[0]);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE fines SET amount_paid = ?, status = ? WHERE fine_id = ?
                    """)) {
                statement.setBigDecimal(1, newPaid);
                statement.setString(2, status);
                statement.setInt(3, fineId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, managerId, "RECORD_FINE_PAYMENT", "FINE", fineId,
                    UiMoney.text(fine.amountPaid()), UiMoney.text(newPaid)
                            + " (" + method.label() + ")");
            NotificationDao.create(connection, fine.borrowerId(), "Payment recorded",
                    "A " + UiMoney.text(payment) + " payment was recorded. Remaining balance: "
                            + UiMoney.text(balanceAfter) + ".",
                    "SYSTEM", fine.transactionId());
        });
        return payment(paymentId[0]);
    }

    public static void waiveFine(int fineId, int managerId, String reason) throws SQLException {
        String cleanReason = requireReason(reason, "Enter the reason for waiving the fine.");
        Database.inTransaction(connection -> {
            Authorization.requireAdmin(connection, managerId);
            LockedFine fine = lockFine(connection, fineId);
            if (fine.status() == FineStatus.WAIVED) {
                throw new SQLException("This fine is already waived.");
            }
            if (fine.status() == FineStatus.PAID) {
                throw new SQLException("A fully paid fine cannot be waived.");
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE fines
                    SET status = 'WAIVED', waived_by = ?, waived_at = NOW(), waiver_reason = ?
                    WHERE fine_id = ?
                    """)) {
                statement.setInt(1, managerId);
                statement.setString(2, truncate(cleanReason, 500));
                statement.setInt(3, fineId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, managerId, "WAIVE_FINE", "FINE", fineId,
                    fine.status().name(), "WAIVED: " + cleanReason);
            NotificationDao.create(connection, fine.borrowerId(), "Fine waived",
                    "A fine was waived. Reason: " + cleanReason,
                    "SYSTEM", fine.transactionId());
        });
    }

    /**
     * Grants a payment-deadline extension. This changes only the payment deadline:
     * the fine amount, the amount already paid and the outstanding balance are
     * preserved and the fine is NOT marked as paid or financially settled.
     */
    public static void setArchived(int fineId, boolean archived, int actorId) throws SQLException {
        Database.inTransaction(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT status, is_archived FROM fines WHERE fine_id = ? FOR UPDATE")) {
                statement.setInt(1, fineId);
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        throw new SQLException("That fine no longer exists.");
                    }
                    String status = rows.getString("status");
                    boolean alreadyArchived = rows.getBoolean("is_archived");
                    if (archived && !alreadyArchived
                            && !"PAID".equals(status) && !"WAIVED".equals(status)) {
                        throw new SQLException("Only fully paid or waived fines can be archived.");
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE fines SET is_archived = ?, archived_at = ?, archived_by = ? "
                            + "WHERE fine_id = ?")) {
                statement.setBoolean(1, archived);
                if (archived) {
                    statement.setTimestamp(2, Timestamp.valueOf(java.time.LocalDateTime.now()));
                    statement.setInt(3, actorId);
                } else {
                    statement.setNull(2, Types.TIMESTAMP);
                    statement.setNull(3, Types.INTEGER);
                }
                statement.setInt(4, fineId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, actorId, archived ? "ARCHIVE_FINE" : "RESTORE_FINE",
                    "FINE", fineId, String.valueOf(!archived), String.valueOf(archived));
        });
    }

    public static void extendPaymentDeadline(int fineId, int managerId, LocalDate newDeadline,
                                             String reason) throws SQLException {
        if (newDeadline == null) {
            throw new SQLException("Choose a new payment deadline.");
        }
        String cleanReason = requireReason(reason,
                "Enter the reason for extending the payment deadline.");
        Database.inTransaction(connection -> {
            Authorization.requireAdmin(connection, managerId);
            LockedFine fine = lockFine(connection, fineId);
            if (fine.status() == FineStatus.WAIVED) {
                throw new SQLException("A waived fine cannot be extended.");
            }
            if (fine.status() == FineStatus.PAID) {
                throw new SQLException("A fully paid fine cannot be extended.");
            }
            LocalDate previousDeadline = null;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT payment_deadline FROM fines WHERE fine_id = ?")) {
                statement.setInt(1, fineId);
                try (ResultSet rows = statement.executeQuery()) {
                    if (rows.next() && rows.getDate("payment_deadline") != null) {
                        previousDeadline = rows.getDate("payment_deadline").toLocalDate();
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO fine_payment_extensions
                        (fine_id, previous_deadline, new_deadline, reason, extended_by)
                    VALUES (?, ?, ?, ?, ?)
                    """)) {
                statement.setInt(1, fineId);
                if (previousDeadline == null) {
                    statement.setNull(2, java.sql.Types.DATE);
                } else {
                    statement.setDate(2, java.sql.Date.valueOf(previousDeadline));
                }
                statement.setDate(3, java.sql.Date.valueOf(newDeadline));
                statement.setString(4, truncate(cleanReason, 500));
                statement.setInt(5, managerId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE fines SET payment_deadline = ? WHERE fine_id = ?")) {
                statement.setDate(1, java.sql.Date.valueOf(newDeadline));
                statement.setInt(2, fineId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, managerId, "EXTEND_FINE_PAYMENT_DEADLINE", "FINE",
                    fineId, previousDeadline == null ? null : previousDeadline.toString(),
                    newDeadline.toString() + ": " + cleanReason);
            NotificationDao.create(connection, fine.borrowerId(), "Payment deadline extended",
                    "The payment deadline for a fine was extended to " + newDeadline
                            + ". The outstanding balance is unchanged.",
                    "SYSTEM", fine.transactionId());
        });
    }

    // Aliases so callers using any of the natural names reach the same operation.
    public static void extendDeadline(int fineId, int managerId, LocalDate newDeadline,
                                     String reason) throws SQLException {
        extendPaymentDeadline(fineId, managerId, newDeadline, reason);
    }

    public static void extendFine(int fineId, int managerId, LocalDate newDeadline,
                                  String reason) throws SQLException {
        extendPaymentDeadline(fineId, managerId, newDeadline, reason);
    }

    public static void extendFineDeadline(int fineId, int managerId, LocalDate newDeadline,
                                          String reason) throws SQLException {
        extendPaymentDeadline(fineId, managerId, newDeadline, reason);
    }

    public static void grantExtension(int fineId, int managerId, LocalDate newDeadline,
                                      String reason) throws SQLException {
        extendPaymentDeadline(fineId, managerId, newDeadline, reason);
    }

    public static void extendPayment(int fineId, int managerId, LocalDate newDeadline,
                                    String reason) throws SQLException {
        extendPaymentDeadline(fineId, managerId, newDeadline, reason);
    }

    public static void extend(int fineId, int managerId, LocalDate newDeadline,
                              String reason) throws SQLException {
        extendPaymentDeadline(fineId, managerId, newDeadline, reason);
    }

    /** True when an unpaid or partially paid fine is linked to the given damage report. */
    public static boolean hasUnpaidFineForDamageReport(Connection connection, int reportId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COUNT(*) FROM fines
                WHERE damage_report_id = ? AND status IN ('UNPAID', 'PARTIALLY_PAID')
                """)) {
            statement.setInt(1, reportId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() && rows.getInt(1) > 0;
            }
        }
    }

    /** True when an unpaid or partially paid overdue fine exists for the transaction. */
    public static boolean hasUnpaidOverdueFineForTransaction(Connection connection,
                                                             int transactionId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COUNT(*) FROM fines
                WHERE transaction_id = ? AND fine_type = 'OVERDUE'
                  AND status IN ('UNPAID', 'PARTIALLY_PAID')
                """)) {
            statement.setInt(1, transactionId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() && rows.getInt(1) > 0;
            }
        }
    }

    private static FinePayment payment(int paymentId) throws SQLException {
        try (Connection connection = Database.getConnection()) {
            List<FinePayment> matches = payments(connection,
                    PAYMENT_COLUMNS + " WHERE p.payment_id = ?", paymentId);
            return matches.isEmpty() ? null : matches.get(0);
        }
    }

    // ------------------------------------------------------------------
    // Locking and helpers
    // ------------------------------------------------------------------

    private record LockedFine(int id, int borrowerId, Integer transactionId,
                              BigDecimal amount, BigDecimal amountPaid, FineStatus status) {
    }

    private record LockedDamage(int reportId, int transactionId, Integer detailId,
                                int apparatusItemId, int quantity, String damageType,
                                String notes, String itemName, int borrowerId,
                                boolean settled) {
    }

    private static LockedFine lockFine(Connection connection, int fineId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT fine_id, borrower_id, transaction_id, amount, amount_paid, status
                FROM fines WHERE fine_id = ? FOR UPDATE
                """)) {
            statement.setInt(1, fineId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("That fine no longer exists.");
                }
                Integer transactionId = rows.getObject("transaction_id") == null
                        ? null : rows.getInt("transaction_id");
                return new LockedFine(rows.getInt("fine_id"), rows.getInt("borrower_id"),
                        transactionId, rows.getBigDecimal("amount"),
                        rows.getBigDecimal("amount_paid"),
                        FineStatus.valueOf(rows.getString("status")));
            }
        }
    }

    private static LockedDamage lockDamage(Connection connection, int reportId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT d.report_id, d.transaction_id, d.detail_id, d.apparatus_item_id,
                       d.quantity, d.damage_type, d.notes, a.name AS item_name,
                       t.borrower_id, d.is_settled
                FROM damage_reports d
                JOIN apparatus_items a ON a.item_id = d.apparatus_item_id
                JOIN borrow_transactions t ON t.transaction_id = d.transaction_id
                WHERE d.report_id = ?
                FOR UPDATE
                """)) {
            statement.setInt(1, reportId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("That damage report no longer exists or is not "
                            + "linked to a borrowing transaction.");
                }
                Integer detailId = rows.getObject("detail_id") == null
                        ? null : rows.getInt("detail_id");
                return new LockedDamage(rows.getInt("report_id"),
                        rows.getInt("transaction_id"), detailId,
                        rows.getInt("apparatus_item_id"), rows.getInt("quantity"),
                        rows.getString("damage_type"), rows.getString("notes"),
                        rows.getString("item_name"), rows.getInt("borrower_id"),
                        rows.getBoolean("is_settled"));
            }
        }
    }

    private static void bind(PreparedStatement statement, Object... parameters)
            throws SQLException {
        for (int i = 0; i < parameters.length; i++) {
            statement.setObject(i + 1, parameters[i]);
        }
    }

    private static String requireReason(String reason, String message) throws SQLException {
        String clean = reason == null ? "" : reason.trim();
        if (clean.isEmpty()) {
            throw new SQLException(message);
        }
        return clean;
    }

    private static String truncate(String value, int length) {
        return value.length() <= length ? value : value.substring(0, length);
    }

    /** Small money formatter shared by DAO messages and screens. */
    static final class UiMoney {
        private UiMoney() {
        }

        static String text(BigDecimal value) {
            return value == null ? "0.00"
                    : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
        }
    }
}
