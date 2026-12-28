package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.db.Sql;
import com.chemlab.model.ApparatusCondition;
import com.chemlab.model.ApparatusItem;
import com.chemlab.security.Authorization;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Module 2: apparatus inventory records. */
public final class ApparatusDao {

    private static final String COLUMNS = """
            SELECT item_id, name, category, description, capacity, condition_status,
                   total_quantity, available_quantity, borrowed_quantity, is_archived
            FROM apparatus_items
            """;

    private ApparatusDao() {
    }

    public static List<ApparatusItem> list(boolean includeArchived, String search) throws SQLException {
        StringBuilder sql = new StringBuilder(COLUMNS).append(" WHERE ");
        sql.append(includeArchived ? "is_archived = TRUE" : "is_archived = FALSE");
        boolean filtered = search != null && !search.isBlank();
        if (filtered) {
            sql.append(" AND (name LIKE ? ESCAPE '!' OR category LIKE ? ESCAPE '!'"
                    + " OR COALESCE(description, '') LIKE ? ESCAPE '!')");
        }
        sql.append(" ORDER BY name");

        List<ApparatusItem> items = new ArrayList<>();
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
                    items.add(map(rows));
                }
            }
        }
        return items;
    }

    public static void create(ApparatusItem item, int actorId) throws SQLException {
        if (item.total() < 0) {
            throw new SQLException("Total quantity cannot be negative.");
        }
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            String sql = """
                    INSERT INTO apparatus_items
                        (name, category, description, capacity, condition_status,
                         total_quantity, available_quantity, borrowed_quantity)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 0)
                    """;
            int available = item.condition().isUsable() ? item.total() : 0;
            int newId;
            try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                statement.setString(1, item.name());
                statement.setString(2, item.category());
                statement.setString(3, blankToNull(item.description()));
                statement.setString(4, blankToNull(item.capacity()));
                statement.setString(5, item.condition().name());
                statement.setInt(6, item.total());
                statement.setInt(7, available);
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    keys.next();
                    newId = keys.getInt(1);
                }
            }
            ActivityLogDao.log(connection, actorId, "CREATE_APPARATUS", "APPARATUS_ITEM", newId,
                    null, describe(item.name(), item.category(), item.condition(), item.total(), available));
            InventoryMovementDao.record(connection, "APPARATUS", newId, null, "CREATED",
                    BigDecimal.valueOf(item.total()), BigDecimal.ZERO,
                    BigDecimal.valueOf(available), null, actorId, "Record created");
        });
    }

    /**
     * Updates the record, keeping borrowed quantities intact: available is always
     * recomputed as total minus borrowed, and condemned (broken) units stay
     * unavailable.
     */
    public static void update(ApparatusItem item, int actorId) throws SQLException {
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            String selectSql = """
                    SELECT total_quantity, available_quantity, borrowed_quantity, condition_status, name
                    FROM apparatus_items
                    WHERE item_id = ?
                    FOR UPDATE
                    """;
            int borrowed;
            int oldTotal;
            String oldSummary;
            try (PreparedStatement statement = connection.prepareStatement(selectSql)) {
                statement.setInt(1, item.id());
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        throw new SQLException("This apparatus record no longer exists.");
                    }
                    borrowed = rows.getInt("borrowed_quantity");
                    oldTotal = rows.getInt("total_quantity");
                    oldSummary = describe(rows.getString("name"), "",
                            ApparatusCondition.valueOf(rows.getString("condition_status")),
                            rows.getInt("total_quantity"), rows.getInt("available_quantity"));
                }
            }
            if (item.total() < borrowed) {
                throw new SQLException("Total quantity cannot be less than the "
                        + borrowed + " unit(s) currently borrowed.");
            }
            int available = item.total() - borrowed;
            if (!item.condition().isUsable()) {
                available = 0;
            }

            String updateSql = """
                    UPDATE apparatus_items
                    SET name = ?, category = ?, description = ?, capacity = ?,
                        condition_status = ?, total_quantity = ?, available_quantity = ?
                    WHERE item_id = ?
                    """;
            try (PreparedStatement statement = connection.prepareStatement(updateSql)) {
                statement.setString(1, item.name());
                statement.setString(2, item.category());
                statement.setString(3, blankToNull(item.description()));
                statement.setString(4, blankToNull(item.capacity()));
                statement.setString(5, item.condition().name());
                statement.setInt(6, item.total());
                statement.setInt(7, available);
                statement.setInt(8, item.id());
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, actorId, "UPDATE_APPARATUS", "APPARATUS_ITEM", item.id(),
                    oldSummary, describe(item.name(), item.category(), item.condition(),
                            item.total(), available));
            if (item.total() != oldTotal) {
                InventoryMovementDao.record(connection, "APPARATUS", item.id(), null, "ADJUSTED",
                        BigDecimal.valueOf(Math.abs(item.total() - oldTotal)),
                        BigDecimal.valueOf(oldTotal), BigDecimal.valueOf(item.total()),
                        null, actorId, "Total quantity adjusted");
            }
        });
    }

    public static void setArchived(int itemId, boolean archived, int actorId) throws SQLException {
        Database.inTransaction(connection -> {
            Authorization.requireStaff(connection, actorId);
            int borrowed;
            String name;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT name, borrowed_quantity FROM apparatus_items WHERE item_id = ? FOR UPDATE")) {
                statement.setInt(1, itemId);
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        throw new SQLException("This apparatus record no longer exists.");
                    }
                    name = rows.getString("name");
                    borrowed = rows.getInt("borrowed_quantity");
                }
            }
            // Hiding a record while units are out would break outstanding-item and
            // clearance checks, so archiving waits until everything is returned.
            if (archived && borrowed > 0) {
                throw new SQLException("Cannot archive \"" + name + "\": " + borrowed
                        + " unit(s) are still borrowed.");
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE apparatus_items SET is_archived = ?, deleted_at = ?, deleted_by = ? WHERE item_id = ?")) {
                statement.setBoolean(1, archived);
                if (archived) {
                    statement.setTimestamp(2, new java.sql.Timestamp(System.currentTimeMillis()));
                    statement.setInt(3, actorId);
                } else {
                    statement.setNull(2, java.sql.Types.TIMESTAMP);
                    statement.setNull(3, java.sql.Types.INTEGER);
                }
                statement.setInt(4, itemId);
                statement.executeUpdate();
            }
            ActivityLogDao.log(connection, actorId,
                    archived ? "ARCHIVE_APPARATUS" : "RESTORE_APPARATUS",
                    "APPARATUS_ITEM", itemId, null, "item_id=" + itemId);
        });
    }

    public static ApparatusItem findById(int itemId) throws SQLException {
        String sql = COLUMNS + " WHERE item_id = ?";
        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, itemId);
            try (ResultSet rows = statement.executeQuery()) {
                if (rows.next()) {
                    return map(rows);
                }
            }
        }
        return null;
    }

    private static ApparatusItem map(ResultSet rows) throws SQLException {
        return new ApparatusItem(
                rows.getInt("item_id"),
                rows.getString("name"),
                rows.getString("category"),
                rows.getString("description"),
                rows.getString("capacity"),
                ApparatusCondition.valueOf(rows.getString("condition_status")),
                rows.getInt("total_quantity"),
                rows.getInt("available_quantity"),
                rows.getInt("borrowed_quantity"),
                rows.getBoolean("is_archived"));
    }

    private static String describe(String name, String category, ApparatusCondition condition,
                                   int total, int available) {
        return name + (category == null || category.isBlank() ? "" : " [" + category + "]")
                + ", condition " + condition.label()
                + ", total " + total + ", available " + available;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
