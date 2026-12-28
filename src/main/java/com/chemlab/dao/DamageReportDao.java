package com.chemlab.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import com.chemlab.db.Database;
import com.chemlab.dao.FineDao;
import com.chemlab.model.DamageReport;
import com.chemlab.security.Authorization;

/** Damage, breakage and loss reports recorded during return inspection. */
public final class DamageReportDao {

    private static final String COLUMNS = """
            SELECT d.report_id, t.transaction_no, a.name AS item_name, d.quantity,
                   d.damage_type, d.notes, u.full_name AS reported_by,
                   d.reported_at, d.is_settled
            FROM damage_reports d
            JOIN apparatus_items a ON a.item_id = d.apparatus_item_id
            LEFT JOIN borrow_transactions t ON t.transaction_id = d.transaction_id
            JOIN users u ON u.user_id = d.reported_by
            """;

    private DamageReportDao() {
    }

    public static List<DamageReport> list(boolean openOnly) throws SQLException {
        StringBuilder sql = new StringBuilder(COLUMNS).append(" WHERE ");
        sql.append(openOnly ? "d.is_settled = FALSE" : "1 = 1");
        sql.append(" ORDER BY d.reported_at DESC, d.report_id DESC");
        List<DamageReport> reports = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql.toString());
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                reports.add(new DamageReport(
                        rows.getInt("report_id"),
                        rows.getString("transaction_no"),
                        rows.getString("item_name"),
                        rows.getInt("quantity"),
                        rows.getString("damage_type"),
                        rows.getString("notes"),
                        rows.getString("reported_by"),
                        rows.getTimestamp("reported_at").toLocalDateTime(),
                        rows.getBoolean("is_settled")));
            }
        }
        return reports;
    }

    /** Marks an obligation as settled (charged, replaced or written off). */
    public static void settle(int reportId, int actorId) throws SQLException {
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            if (FineDao.hasUnpaidFineForDamageReport(connection, reportId)) {
                throw new SQLException("This damage report cannot be settled while its "
                        + "assessed fine remains unpaid. Settle the fine in full first.");
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE damage_reports SET is_settled = TRUE
                    WHERE report_id = ? AND is_settled = FALSE
                    """)) {
                statement.setInt(1, reportId);
                if (statement.executeUpdate() == 0) {
                    throw new SQLException(
                            "That damage report no longer exists or was already settled.");
                }
            }
            ActivityLogDao.log(connection, actorId, "SETTLE_DAMAGE_REPORT", "DAMAGE_REPORT",
                    reportId, "is_settled=FALSE", "is_settled=TRUE");
        });
    }

    /** Open damage obligations belonging to one borrower, used by the clearance check. */
    static int unsettledForBorrower(Connection connection, int userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COUNT(*)
                FROM damage_reports d
                JOIN borrow_transactions t ON t.transaction_id = d.transaction_id
                WHERE d.is_settled = FALSE AND t.borrower_id = ?
                """)) {
            statement.setInt(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getInt(1) : 0;
            }
        }
    }
}
