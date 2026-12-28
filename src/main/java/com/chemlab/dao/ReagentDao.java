package com.chemlab.dao;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

import com.chemlab.db.Database;
import com.chemlab.db.Sql;
import com.chemlab.model.Reagent;
import com.chemlab.security.Authorization;

/** Module 3: reagent inventory and stock monitoring. */
public final class ReagentDao {

    private ReagentDao() {
    }

    public static List<Reagent> list(boolean includeArchived, String search) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT reagent_id, name, formula, concentration, quantity_available, unit,
                       expiration_date, min_stock_level, is_contaminated, storage_notes, is_archived
                FROM reagents
                WHERE\s""");
        sql.append(includeArchived ? "is_archived = TRUE" : "is_archived = FALSE");
        boolean filtered = search != null && !search.isBlank();
        if (filtered) {
            sql.append(" AND (name LIKE ? ESCAPE '!' OR COALESCE(formula, '') LIKE ? ESCAPE '!'"
                    + " OR COALESCE(concentration, '') LIKE ? ESCAPE '!')");
        }
        sql.append(" ORDER BY name");

        List<Reagent> reagents = new ArrayList<>();
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            if (filtered) {
                String pattern = Sql.likePattern(search);
                statement.setString(1, pattern);
                statement.setString(2, pattern);
                statement.setString(3, pattern);
            }
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    reagents.add(map(rows));
                }
            }
        }
        return reagents;
    }

    public static void create(Reagent reagent, int actorId) throws SQLException {
        requireNonNegative(reagent.quantity());
        requireNonNegative(reagent.minStock());
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            String sql = """
                    INSERT INTO reagents
                        (name, formula, concentration, quantity_available, unit, expiration_date,
                         min_stock_level, is_contaminated, storage_notes)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """;
            int newId;
            try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                bindDetails(statement, reagent);
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    keys.next();
                    newId = keys.getInt(1);
                }
            }
            ActivityLogDao.log(connection, actorId, "CREATE_REAGENT", "REAGENT", newId,
                    null, describe(reagent));
            InventoryMovementDao.record(connection, "REAGENT", null, newId, "CREATED",
                    reagent.quantity(), BigDecimal.ZERO, reagent.quantity(), null, actorId,
                    "Record created");
        });
    }

    public static void update(Reagent reagent, int actorId) throws SQLException {
        requireNonNegative(reagent.quantity());
        requireNonNegative(reagent.minStock());
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            BigDecimal oldQuantity;
            String oldSummary;
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT name, quantity_available, unit, expiration_date, min_stock_level, is_contaminated
                    FROM reagents WHERE reagent_id = ? FOR UPDATE
                    """)) {
                statement.setInt(1, reagent.id());
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        throw new SQLException("This reagent record no longer exists.");
                    }
                    oldQuantity = rows.getBigDecimal("quantity_available");
                    oldSummary = rows.getString("name") + ", quantity "
                            + oldQuantity.stripTrailingZeros().toPlainString()
                            + " " + rows.getString("unit")
                            + ", expires " + rows.getDate("expiration_date")
                            + ", contaminated " + rows.getBoolean("is_contaminated");
                }
            }

            String sql = """
                    UPDATE reagents
                    SET name = ?, formula = ?, concentration = ?, quantity_available = ?,
                        unit = ?, expiration_date = ?, min_stock_level = ?,
                        is_contaminated = ?, storage_notes = ?
                    WHERE reagent_id = ?
                    """;
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bindDetails(statement, reagent);
                statement.setInt(10, reagent.id());
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, actorId, "UPDATE_REAGENT", "REAGENT", reagent.id(),
                    oldSummary, describe(reagent));
            if (oldQuantity.compareTo(reagent.quantity()) != 0) {
                InventoryMovementDao.record(connection, "REAGENT", null, reagent.id(), "ADJUSTED",
                        oldQuantity.subtract(reagent.quantity()).abs(), oldQuantity,
                        reagent.quantity(), null, actorId, "Quantity adjusted");
            }
        });
    }

    /** Adds received stock (Module 3: quantity received). */
    public static void receive(int reagentId, BigDecimal quantity, int actorId) throws SQLException {
        if (quantity == null || quantity.signum() <= 0) {
            throw new SQLException("Received quantity must be greater than zero.");
        }
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            BigDecimal before = lockQuantity(connection, reagentId);
            BigDecimal after = before.add(quantity);
            updateQuantity(connection, reagentId, after);
            InventoryMovementDao.record(connection, "REAGENT", null, reagentId, "RECEIVED",
                    quantity, before, after, null, actorId, "Stock received");
            ActivityLogDao.log(connection, actorId, "RECEIVE_REAGENT", "REAGENT", reagentId,
                    before.stripTrailingZeros().toPlainString() + " on hand",
                    after.stripTrailingZeros().toPlainString() + " on hand (+"
                            + quantity.stripTrailingZeros().toPlainString() + ")");
        });
    }

    /** Removes stock for a dispensing or disposal record. */
    public static void deduct(int reagentId, BigDecimal quantity, int actorId,
                              String action) throws SQLException {
        if (quantity == null || quantity.signum() <= 0) {
            throw new SQLException("Quantity must be greater than zero.");
        }
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            BigDecimal before = lockQuantity(connection, reagentId);
            if (before.compareTo(quantity) < 0) {
                throw new SQLException("Only "
                        + before.stripTrailingZeros().toPlainString()
                        + " is available, so this quantity cannot be recorded.");
            }
            BigDecimal after = before.subtract(quantity);
            updateQuantity(connection, reagentId, after);
            InventoryMovementDao.record(connection, "REAGENT", null, reagentId,
                    action != null && action.toUpperCase(java.util.Locale.ROOT).contains("DISPOSE")
                            ? "DISPOSED" : "DISPENSED",
                    quantity, before, after, null, actorId, action);
            ActivityLogDao.log(connection, actorId, action, "REAGENT", reagentId,
                    before.stripTrailingZeros().toPlainString() + " on hand",
                    after.stripTrailingZeros().toPlainString() + " on hand (-"
                            + quantity.stripTrailingZeros().toPlainString() + ")");
        });
    }

    public static void setArchived(int reagentId, boolean archived, int actorId) throws SQLException {
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE reagents SET is_archived = ?, deleted_at = ?, deleted_by = ? WHERE reagent_id = ?")) {
                statement.setBoolean(1, archived);
                if (archived) {
                    statement.setTimestamp(2, new java.sql.Timestamp(System.currentTimeMillis()));
                    statement.setInt(3, actorId);
                } else {
                    statement.setNull(2, java.sql.Types.TIMESTAMP);
                    statement.setNull(3, java.sql.Types.INTEGER);
                }
                statement.setInt(4, reagentId);
                if (statement.executeUpdate() == 0) {
                    throw new SQLException("This reagent record no longer exists.");
                }
            }
            ActivityLogDao.log(connection, actorId,
                    archived ? "ARCHIVE_REAGENT" : "RESTORE_REAGENT",
                    "REAGENT", reagentId, null, "reagent_id=" + reagentId);
        });
    }

    private static BigDecimal lockQuantity(Connection connection, int reagentId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT quantity_available FROM reagents WHERE reagent_id = ? FOR UPDATE")) {
            statement.setInt(1, reagentId);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("This reagent record no longer exists.");
                }
                return rows.getBigDecimal("quantity_available");
            }
        }
    }

    private static void updateQuantity(Connection connection, int reagentId, BigDecimal quantity)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE reagents SET quantity_available = ? WHERE reagent_id = ?")) {
            statement.setBigDecimal(1, quantity);
            statement.setInt(2, reagentId);
            statement.executeUpdate();
        }
    }

    private static void bindDetails(PreparedStatement statement, Reagent reagent) throws SQLException {
        statement.setString(1, reagent.name());
        statement.setString(2, blankToNull(reagent.formula()));
        statement.setString(3, blankToNull(reagent.concentration()));
        statement.setBigDecimal(4, reagent.quantity());
        statement.setString(5, reagent.unit());
        if (reagent.expiration() == null) {
            statement.setNull(6, Types.DATE);
        } else {
            statement.setDate(6, Date.valueOf(reagent.expiration()));
        }
        statement.setBigDecimal(7, reagent.minStock());
        statement.setBoolean(8, reagent.contaminated());
        statement.setString(9, blankToNull(reagent.storageNotes()));
    }

    public static Reagent findById(int reagentId) throws SQLException {
        String sql = """
                SELECT reagent_id, name, formula, concentration, quantity_available, unit,
                       expiration_date, min_stock_level, is_contaminated, storage_notes, is_archived
                FROM reagents
                WHERE reagent_id = ?
                """;
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, reagentId);
            try (ResultSet rows = statement.executeQuery()) {
                if (rows.next()) {
                    return map(rows);
                }
            }
        }
        return null;
    }

    private static Reagent map(ResultSet rows) throws SQLException {
        Date expiration = rows.getDate("expiration_date");
        return new Reagent(
                rows.getInt("reagent_id"),
                rows.getString("name"),
                rows.getString("formula"),
                rows.getString("concentration"),
                rows.getBigDecimal("quantity_available"),
                rows.getString("unit"),
                expiration == null ? null : expiration.toLocalDate(),
                rows.getBigDecimal("min_stock_level"),
                rows.getBoolean("is_contaminated"),
                rows.getString("storage_notes"),
                rows.getBoolean("is_archived"));
    }

    private static void requireNonNegative(BigDecimal value) throws SQLException {
        if (value == null || value.signum() < 0) {
            throw new SQLException("Quantity cannot be negative.");
        }
    }

    private static String describe(Reagent reagent) {
        return reagent.name()
                + (reagent.formula() == null || reagent.formula().isBlank() ? "" : " (" + reagent.formula() + ")")
                + ", quantity " + reagent.quantity().stripTrailingZeros().toPlainString()
                + " " + reagent.unit()
                + (reagent.expiration() == null ? "" : ", expires " + reagent.expiration());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
