package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.security.Authorization;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;

/** Records reagent disposal and removes the disposed volume from stock. */
public final class ReagentDisposalDao {

    private static final String[] REASONS = {"EXPIRED", "CONTAMINATED", "SPILLAGE", "OTHER"};

    private ReagentDisposalDao() {
    }

    public static String[] reasons() {
        return REASONS.clone();
    }

    public static void dispose(int reagentId, BigDecimal quantity, String reason, String notes,
                               int actorId) throws SQLException {
        if (quantity == null || quantity.signum() <= 0) {
            throw new SQLException("Disposed quantity must be greater than zero.");
        }
        String cleanReason = reason == null ? "" : reason.trim().toUpperCase(Locale.ROOT);
        boolean known = false;
        for (String allowed : REASONS) {
            if (allowed.equals(cleanReason)) {
                known = true;
                break;
            }
        }
        if (!known) {
            throw new SQLException("Choose a disposal reason: EXPIRED, CONTAMINATED, SPILLAGE or OTHER.");
        }

        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            String name;
            String unit;
            BigDecimal before;
            boolean archived;
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT name, unit, quantity_available, is_archived
                    FROM reagents WHERE reagent_id = ? FOR UPDATE
                    """)) {
                statement.setInt(1, reagentId);
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        throw new SQLException("This reagent record no longer exists.");
                    }
                    name = rows.getString("name");
                    unit = rows.getString("unit");
                    before = rows.getBigDecimal("quantity_available");
                    archived = rows.getBoolean("is_archived");
                }
            }
            if (archived) {
                throw new SQLException("\"" + name + "\" is archived; restore it first.");
            }
            if (before.compareTo(quantity) < 0) {
                throw new SQLException("Only " + before.stripTrailingZeros().toPlainString() + " "
                        + unit + " is on hand, so that quantity cannot be disposed.");
            }
            BigDecimal after = before.subtract(quantity);
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE reagents SET quantity_available = ? WHERE reagent_id = ?")) {
                statement.setBigDecimal(1, after);
                statement.setInt(2, reagentId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO reagent_disposals
                        (reagent_id, quantity, unit, reason, notes, disposed_by)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """)) {
                statement.setInt(1, reagentId);
                statement.setBigDecimal(2, quantity);
                statement.setString(3, unit);
                statement.setString(4, cleanReason);
                if (notes == null || notes.isBlank()) {
                    statement.setNull(5, java.sql.Types.VARCHAR);
                } else {
                    statement.setString(5, notes.trim());
                }
                statement.setInt(6, actorId);
                statement.executeUpdate();
            }
            InventoryMovementDao.record(connection, "REAGENT", null, reagentId, "DISPOSED",
                    quantity, before, after, null, actorId,
                    "Disposed (" + cleanReason + ")");
            ActivityLogDao.log(connection, actorId, "DISPOSE_REAGENT", "REAGENT", reagentId,
                    before.stripTrailingZeros().toPlainString() + " " + unit + " on hand",
                    after.stripTrailingZeros().toPlainString() + " " + unit + " on hand ("
                            + cleanReason + ")");
        });
    }
}
