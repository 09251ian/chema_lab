package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.model.DashboardStat;
import com.chemlab.model.DashboardSummary;
import com.chemlab.model.Role;
import com.chemlab.model.User;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Role-specific dashboard numbers, always read from the database. */
public final class DashboardDao {

    private DashboardDao() {
    }

    public static DashboardSummary summary(User user) throws SQLException {
        return switch (user.role()) {
            case ADMIN -> admin();
            case TECHNICIAN -> technician();
            default -> borrower(user);
        };
    }

    private static DashboardSummary admin() throws SQLException {
        String sql = """
                SELECT
                  (SELECT COUNT(*) FROM users WHERE is_active = TRUE) AS active_users,
                  (SELECT COUNT(*) FROM apparatus_items WHERE is_archived = FALSE) AS apparatus,
                  (SELECT COUNT(*) FROM reagents WHERE is_archived = FALSE) AS reagents,
                  (SELECT COUNT(*) FROM borrow_transactions
                    WHERE status IN ('BORROWED','PARTIALLY_RETURNED')) AS open_loans,
                  (SELECT COUNT(*) FROM borrow_transactions WHERE status = 'PENDING') AS pending,
                  (SELECT COUNT(*) FROM borrow_transactions
                    WHERE status IN ('BORROWED','PARTIALLY_RETURNED')
                      AND expected_return_date < CURDATE()) AS overdue
                """;
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            rows.next();
            int pending = rows.getInt("pending");
            int overdue = rows.getInt("overdue");
            List<DashboardStat> stats = new ArrayList<>();
            stats.add(new DashboardStat("Active accounts", value(rows.getInt("active_users")),
                    "can sign in", "brand"));
            stats.add(new DashboardStat("Apparatus records", value(rows.getInt("apparatus")),
                    "active in inventory", "info"));
            stats.add(new DashboardStat("Reagent records", value(rows.getInt("reagents")),
                    "chemicals tracked", "info"));
            stats.add(new DashboardStat("Active borrowings", value(rows.getInt("open_loans")),
                    "released and not yet returned", "brand"));
            stats.add(new DashboardStat("Pending requests", value(pending),
                    "awaiting review", "warning"));
            stats.add(new DashboardStat("Overdue borrowings", value(overdue),
                    "past expected return", "danger"));

            if (overdue > 0) {
                return new DashboardSummary(stats,
                        overdue + (overdue == 1 ? " borrowing is" : " borrowings are") + " overdue",
                        "Follow up with borrowers and record the returns to clear them.", "danger");
            }
            if (pending > 0) {
                return new DashboardSummary(stats,
                        pending + (pending == 1 ? " request is" : " requests are") + " waiting",
                        "Review the borrowing desk to approve or reject them.", "warning");
            }
            return new DashboardSummary(stats, "System is up to date",
                    "No overdue borrowings and no requests waiting for review.", "success");
        }
    }

    private static DashboardSummary technician() throws SQLException {
        String sql = """
                SELECT
                  (SELECT COUNT(*) FROM borrow_transactions WHERE status = 'PENDING') AS pending,
                  (SELECT COUNT(*) FROM borrow_transactions
                    WHERE status IN ('BORROWED','PARTIALLY_RETURNED')) AS open_loans,
                  (SELECT COALESCE(SUM(borrowed_quantity), 0) FROM apparatus_items
                    WHERE is_archived = FALSE) AS borrowed_units,
                  (SELECT COUNT(*) FROM borrow_transactions
                    WHERE status IN ('BORROWED','PARTIALLY_RETURNED')
                      AND expected_return_date < CURDATE()) AS overdue,
                  (SELECT COUNT(*) FROM reagents
                    WHERE is_archived = FALSE AND is_contaminated = FALSE
                      AND quantity_available > 0
                      AND (expiration_date IS NULL OR expiration_date >= CURDATE())
                      AND quantity_available < min_stock_level) AS low_stock,
                  (SELECT COUNT(*) FROM reagents
                    WHERE is_archived = FALSE AND expiration_date IS NOT NULL
                      AND expiration_date <= DATE_ADD(CURDATE(), INTERVAL 30 DAY)) AS expiring
                """;
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            rows.next();
            int pending = rows.getInt("pending");
            int overdue = rows.getInt("overdue");
            int lowStock = rows.getInt("low_stock");
            int expiring = rows.getInt("expiring");
            List<DashboardStat> stats = new ArrayList<>();
            stats.add(new DashboardStat("Pending requests", value(pending),
                    "awaiting review", "warning"));
            stats.add(new DashboardStat("Active borrowings", value(rows.getInt("open_loans")),
                    "awaiting return", "brand"));
            stats.add(new DashboardStat("Apparatus out", value(rows.getInt("borrowed_units")),
                    "units with borrowers", "info"));
            stats.add(new DashboardStat("Overdue borrowings", value(overdue),
                    "past expected return", "danger"));
            stats.add(new DashboardStat("Low stock", value(lowStock),
                    "below minimum level", "warning"));
            stats.add(new DashboardStat("Expiring soon", value(expiring),
                    "expired or within 30 days", "warning"));

            if (overdue > 0) {
                return new DashboardSummary(stats,
                        overdue + (overdue == 1 ? " borrowing is" : " borrowings are") + " overdue",
                        "Send a reminder, then record the return at the borrowing desk.", "danger");
            }
            if (pending > 0) {
                return new DashboardSummary(stats,
                        pending + (pending == 1 ? " request is" : " requests are") + " waiting",
                        "Approve or reject them, then release the approved items.", "warning");
            }
            if (expiring > 0 || lowStock > 0) {
                return new DashboardSummary(stats, "Inventory needs attention",
                        "Review reagents that are low, expired or expiring within 30 days.",
                        "warning");
            }
            return new DashboardSummary(stats, "Laboratory is up to date",
                    "No overdue borrowings, pending requests or stock alerts.", "success");
        }
    }

    private static DashboardSummary borrower(User user) throws SQLException {
        String sql = """
                SELECT
                  (SELECT COUNT(*) FROM borrow_transactions
                    WHERE borrower_id = ? AND status = 'PENDING') AS pending,
                  (SELECT COUNT(*) FROM borrow_transactions
                    WHERE borrower_id = ? AND status = 'APPROVED') AS approved,
                  (SELECT COUNT(*) FROM borrow_transactions
                    WHERE borrower_id = ? AND status IN ('BORROWED','PARTIALLY_RETURNED')) AS active,
                  (SELECT COALESCE(SUM(d.quantity - d.quantity_returned), 0)
                     FROM transaction_details d
                     JOIN borrow_transactions t ON t.transaction_id = d.transaction_id
                    WHERE t.borrower_id = ? AND d.item_type = 'APPARATUS'
                      AND t.status IN ('BORROWED','PARTIALLY_RETURNED')) AS outstanding,
                  (SELECT COUNT(*) FROM borrow_transactions
                    WHERE borrower_id = ? AND status IN ('BORROWED','PARTIALLY_RETURNED')
                      AND expected_return_date < CURDATE()) AS overdue
                """;
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 1; i <= 5; i++) {
                statement.setInt(i, user.id());
            }
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                int pending = rows.getInt("pending");
                int approved = rows.getInt("approved");
                int overdue = rows.getInt("overdue");
                BigDecimal outstanding = rows.getBigDecimal("outstanding");
                var clearance = BorrowDao.clearance(user.id());

                List<DashboardStat> stats = new ArrayList<>();
                stats.add(new DashboardStat("My pending requests", value(pending),
                        "waiting for review", "warning"));
                stats.add(new DashboardStat("Approved", value(approved),
                        "waiting to be released", "info"));
                stats.add(new DashboardStat("Active borrowings", value(rows.getInt("active")),
                        "items with me", "brand"));
                stats.add(new DashboardStat("Outstanding items", text(outstanding),
                        "apparatus units to return", "info"));
                stats.add(new DashboardStat("Overdue", value(overdue),
                        "past expected return", "danger"));
                stats.add(new DashboardStat("Clearance",
                        clearance.cleared() ? "Cleared" : "Not cleared",
                        clearance.cleared() ? "no obligations" : "see clearance screen",
                        clearance.cleared() ? "success" : "danger"));

                if (!clearance.cleared()) {
                    return new DashboardSummary(stats, "You are not cleared yet",
                            clearance.reasons().get(0), "danger");
                }
                if (overdue > 0) {
                    return new DashboardSummary(stats,
                            overdue + (overdue == 1 ? " borrowing is" : " borrowings are") + " overdue",
                            "Return the items as soon as possible to restore your clearance.",
                            "danger");
                }
                if (pending > 0 || approved > 0) {
                    return new DashboardSummary(stats, "Requests in progress",
                            "You have requests waiting to be reviewed or released.", "warning");
                }
                return new DashboardSummary(stats, "You are cleared",
                        "No outstanding apparatus, overdue items or damage obligations.",
                        "success");
            }
        }
    }

    /** Only used to keep the role import meaningful for the switch above. */
    static boolean isBorrower(Role role) {
        return role == Role.STUDENT || role == Role.INSTRUCTOR;
    }

    private static String value(int number) {
        return String.valueOf(number);
    }

    private static String text(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }
}
