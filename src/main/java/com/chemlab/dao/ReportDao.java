package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.db.Sql;
import com.chemlab.model.ClearanceSummary;
import com.chemlab.model.Report;
import com.chemlab.model.Role;
import com.chemlab.model.User;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Read-only reports built from live rows; nothing here invents data. */
public final class ReportDao {

    private ReportDao() {
    }

    public static Report apparatusInventory() throws SQLException {
        return new Report("Apparatus inventory",
                List.of("ID", "Name", "Category", "Condition", "Total", "Available",
                        "Borrowed", "Unavailable", "Archived"),
                query("""
                        SELECT item_id, name, category, condition_status, total_quantity,
                               available_quantity, borrowed_quantity,
                               (total_quantity - available_quantity - borrowed_quantity)
                                   AS unavailable,
                               is_archived
                        FROM apparatus_items
                        ORDER BY name
                        """));
    }

    public static Report reagentInventory() throws SQLException {
        return new Report("Reagent inventory",
                List.of("ID", "Name", "Formula", "Concentration", "Quantity", "Unit",
                        "Expires", "Min stock", "Contaminated", "Archived"),
                query("""
                        SELECT reagent_id, name, formula, concentration, quantity_available,
                               unit, expiration_date, min_stock_level, is_contaminated, is_archived
                        FROM reagents
                        ORDER BY name
                        """));
    }

    public static Report damagedApparatus() throws SQLException {
        return new Report("Damaged and unavailable apparatus",
                List.of("ID", "Name", "Category", "Condition", "Total", "Available",
                        "Borrowed", "Unavailable"),
                query("""
                        SELECT item_id, name, category, condition_status, total_quantity,
                               available_quantity, borrowed_quantity,
                               (total_quantity - available_quantity - borrowed_quantity)
                                   AS unavailable
                        FROM apparatus_items
                        WHERE condition_status IN ('BROKEN','UNDER_REPAIR','CONDEMNED')
                           OR total_quantity > available_quantity + borrowed_quantity
                        ORDER BY name
                        """));
    }

    public static Report lowStockReagents() throws SQLException {
        return new Report("Low-stock reagents",
                List.of("Reagent", "Formula", "Quantity", "Unit", "Min stock", "Shortfall"),
                query("""
                        SELECT name, formula, quantity_available, unit, min_stock_level,
                               (min_stock_level - quantity_available) AS shortfall
                        FROM reagents
                        WHERE is_archived = FALSE AND is_contaminated = FALSE
                          AND quantity_available > 0
                          AND (expiration_date IS NULL OR expiration_date >= CURDATE())
                          AND quantity_available < min_stock_level
                        ORDER BY shortfall DESC
                        """));
    }

    public static Report expiredReagents() throws SQLException {
        return new Report("Expired reagents",
                List.of("Reagent", "Formula", "Quantity", "Unit", "Expired on", "Contaminated",
                        "Storage"),
                query("""
                        SELECT name, formula, quantity_available, unit, expiration_date,
                               is_contaminated, storage_notes
                        FROM reagents
                        WHERE is_archived = FALSE AND expiration_date IS NOT NULL
                          AND expiration_date < CURDATE()
                        ORDER BY expiration_date
                        """));
    }

    public static Report requests(String status) throws SQLException {
        String title = switch (status) {
            case "PENDING" -> "Pending requests";
            case "APPROVED" -> "Approved requests";
            case "REJECTED" -> "Rejected requests";
            default -> status + " requests";
        };
        return new Report(title, transactionColumns(),
                query(transactionSql() + " WHERE t.status = ? ORDER BY t.requested_at", status));
    }

    public static Report loans(LocalDate from, LocalDate to, String search) throws SQLException {
        List<Object> parameters = new ArrayList<>();
        StringBuilder sql = new StringBuilder(transactionSql()).append(" WHERE 1 = 1");
        sql.append(range("t.requested_at", from, to, parameters));
        if (search != null && !search.isBlank()) {
                        sql.append(" AND (b.full_name LIKE ? ESCAPE '!'"
                    + " OR t.transaction_no LIKE ? ESCAPE '!'"
                    + " OR b.contact_number LIKE ? ESCAPE '!'"
                    + " OR b.id_number LIKE ? ESCAPE '!')");
            String pattern = Sql.likePattern(search);
            parameters.add(pattern);
            parameters.add(pattern);
            parameters.add(pattern);
            parameters.add(pattern);
        }
        sql.append(" ORDER BY t.requested_at DESC, t.transaction_id DESC");
        return new Report("Borrowing history", transactionColumns(),
                query(sql.toString(), parameters.toArray()));
    }

    public static Report overdueLoans() throws SQLException {
        return new Report("Overdue transactions", transactionColumns(),
                query(transactionSql() + """
                         WHERE t.status IN ('BORROWED','PARTIALLY_RETURNED')
                           AND t.expected_return_date IS NOT NULL
                           AND t.expected_return_date < CURDATE()
                         ORDER BY t.expected_return_date
                        """));
    }

    public static Report unreturnedApparatus() throws SQLException {
        return new Report("Unreturned apparatus",
                List.of("Transaction", "Borrower", "Apparatus", "Released", "Returned",
                        "Outstanding", "Due", "State"),
                query("""
                        SELECT t.transaction_no, b.full_name, a.name, d.quantity,
                               d.quantity_returned, (d.quantity - d.quantity_returned) AS outstanding,
                               t.expected_return_date,
                               CASE WHEN t.expected_return_date < CURDATE()
                                    THEN 'Overdue' ELSE 'On loan' END AS state
                        FROM transaction_details d
                        JOIN borrow_transactions t ON t.transaction_id = d.transaction_id
                        JOIN apparatus_items a ON a.item_id = d.apparatus_item_id
                        JOIN users b ON b.user_id = t.borrower_id
                        WHERE d.item_type = 'APPARATUS'
                          AND d.quantity > d.quantity_returned
                          AND t.status IN ('BORROWED','PARTIALLY_RETURNED')
                        ORDER BY t.expected_return_date, a.name
                        """));
    }

    public static Report fines() throws SQLException {
        return new Report("Fines and penalties",
                List.of("Fine ID", "Borrower", "Borrower ID", "Item", "Transaction",
                        "Type", "Description", "Amount", "Paid", "Balance", "Status",
                        "Date issued", "Assessed by"),
                query("""
                        SELECT f.fine_id, u.full_name, u.id_number, f.item_name,
                               COALESCE(t.transaction_no, ''), f.fine_type, f.description,
                               f.amount, f.amount_paid,
                               CASE WHEN f.status = 'WAIVED' THEN 0
                                    ELSE (f.amount - f.amount_paid) END,
                               f.status, f.issued_at, COALESCE(a.full_name, '')
                        FROM fines f
                        JOIN users u ON u.user_id = f.borrower_id
                        LEFT JOIN borrow_transactions t ON t.transaction_id = f.transaction_id
                        LEFT JOIN users a ON a.user_id = f.assessed_by
                        ORDER BY f.issued_at DESC, f.fine_id DESC
                        """));
    }

    public static Report finePayments() throws SQLException {
        return new Report("Fine payment ledger",
                List.of("Reference", "Payment date", "Borrower", "Item", "Fine type",
                        "Amount", "Method", "Balance after", "Received by", "Remarks"),
                query("""
                        SELECT p.reference_no, p.payment_date, u.full_name, f.item_name,
                               f.fine_type, p.amount, p.method, p.balance_after,
                               r.full_name, COALESCE(p.remarks, '')
                        FROM fine_payments p
                        JOIN fines f ON f.fine_id = p.fine_id
                        JOIN users u ON u.user_id = f.borrower_id
                        JOIN users r ON r.user_id = p.received_by
                        ORDER BY p.payment_date DESC, p.payment_id DESC
                        """));
    }

    public static Report damageReports() throws SQLException {
        return new Report("Damage, breakage and loss reports",
                List.of("ID", "Transaction", "Apparatus", "Quantity", "Type", "Notes",
                        "Reported by", "Reported at", "Status"),
                query("""
                        SELECT d.report_id, t.transaction_no, a.name, d.quantity, d.damage_type,
                               d.notes, u.full_name, d.reported_at, d.is_settled
                        FROM damage_reports d
                        JOIN apparatus_items a ON a.item_id = d.apparatus_item_id
                        LEFT JOIN borrow_transactions t ON t.transaction_id = d.transaction_id
                        JOIN users u ON u.user_id = d.reported_by
                        ORDER BY d.reported_at DESC
                        """));
    }

    public static Report movementHistory(LocalDate from, LocalDate to) throws SQLException {
        List<Object> parameters = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
                SELECT m.created_at, m.movement_type, m.item_type,
                       COALESCE(a.name, r.name, 'Unknown item') AS item_name,
                       m.quantity, m.previous_quantity, m.new_quantity,
                       t.transaction_no, u.full_name, m.remarks
                FROM inventory_movements m
                LEFT JOIN apparatus_items a ON a.item_id = m.apparatus_item_id
                LEFT JOIN reagents r ON r.reagent_id = m.reagent_id
                LEFT JOIN borrow_transactions t ON t.transaction_id = m.transaction_id
                LEFT JOIN users u ON u.user_id = m.performed_by
                WHERE 1 = 1
                """);
        sql.append(range("m.created_at", from, to, parameters));
        sql.append(" ORDER BY m.created_at DESC, m.movement_id DESC");
        return new Report("Inventory movement history",
                List.of("When", "Movement", "Item type", "Item", "Quantity", "Before",
                        "After", "Transaction", "By", "Remarks"),
                query(sql.toString(), parameters.toArray()));
    }

    public static Report auditLog(LocalDate from, LocalDate to) throws SQLException {
        List<Object> parameters = new ArrayList<>();
        StringBuilder sql = new StringBuilder("""
                SELECT l.created_at, COALESCE(u.full_name, 'System') AS actor, l.action,
                       l.entity_type, l.entity_id, l.old_value, l.new_value
                FROM activity_logs l
                LEFT JOIN users u ON u.user_id = l.user_id
                WHERE 1 = 1
                """);
        sql.append(range("l.created_at", from, to, parameters));
        sql.append(" ORDER BY l.created_at DESC, l.log_id DESC");
        return new Report("System activity log",
                List.of("When", "User", "Action", "Record type", "Record", "Before", "After"),
                query(sql.toString(), parameters.toArray()));
    }

    /** Clearance for every account, computed from the same rules the clearance screen uses. */
    public static Report clearances() throws SQLException {
        List<List<String>> rows = new ArrayList<>();
        for (User user : UserDao.listAll()) {
            ClearanceSummary summary = BorrowDao.clearance(user.id());
            rows.add(List.of(
                    user.fullName(),
                    user.username(),
                    user.role().label(),
                    user.active() ? "Active" : "Deactivated",
                    summary.statusLabel(),
                    summary.reasons().isEmpty() ? "-" : String.join("; ", summary.reasons())));
        }
        return new Report("Laboratory clearance",
                List.of("Name", "Username", "Role", "Account", "Clearance", "Reasons"), rows);
    }

    private static String transactionSql() {
        return """
                SELECT t.transaction_no AS transaction_no, b.full_name AS borrower,
                       b.id_number AS id_number, b.contact_number AS contact_number,
                       t.status AS status, t.requested_at AS requested_at,
                       COALESCE(rv.full_name, '') AS reviewer,
                       t.release_date AS release_date, t.expected_return_date AS due_date,
                       (SELECT COUNT(*) FROM transaction_details d
                         WHERE d.transaction_id = t.transaction_id) AS line_count,
                       (SELECT COALESCE(SUM(d.quantity - d.quantity_returned), 0)
                          FROM transaction_details d
                         WHERE d.transaction_id = t.transaction_id
                           AND d.item_type = 'APPARATUS') AS outstanding
                FROM borrow_transactions t
                JOIN users b ON b.user_id = t.borrower_id
                LEFT JOIN users rv ON rv.user_id = t.reviewed_by
                """;
    }

    private static List<String> transactionColumns() {
        return List.of("Transaction", "Borrower", "ID Number", "Contact", "Status", "Requested",
                "Reviewed by", "Released", "Due", "Items", "Outstanding");
    }

    /** Builds a date window with a half-open upper bound, so "to" includes that day. */
    private static String range(String column, LocalDate from, LocalDate to,
                                List<Object> parameters) {
        StringBuilder clause = new StringBuilder();
        if (from != null) {
            clause.append(" AND ").append(column).append(" >= ?");
            parameters.add(Date.valueOf(from));
        }
        if (to != null) {
            clause.append(" AND ").append(column).append(" < ?");
            parameters.add(Date.valueOf(to.plusDays(1)));
        }
        return clause.toString();
    }

    private static List<List<String>> query(String sql, Object... parameters) throws SQLException {
        List<List<String>> rows = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            try (ResultSet result = statement.executeQuery()) {
                ResultSetMetaData meta = result.getMetaData();
                int columnCount = meta.getColumnCount();
                while (result.next()) {
                    List<String> row = new ArrayList<>(columnCount);
                    for (int column = 1; column <= columnCount; column++) {
                        row.add(format(result.getObject(column)));
                    }
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    private static String format(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.stripTrailingZeros().toPlainString();
        }
        if (value instanceof Boolean flag) {
            return flag ? "Yes" : "No";
        }
        return value.toString();
    }
}
