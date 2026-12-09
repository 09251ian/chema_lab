package com.chemlab.dao;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;

/**
 * Inventory movement ledger. Every stock change writes one row here, so history
 * never has to be reconstructed from the current balance.
 */
public final class InventoryMovementDao {

    private InventoryMovementDao() {
    }

    public static void record(Connection connection, String itemType, Integer apparatusItemId,
                              Integer reagentId, String movementType, BigDecimal quantity,
                              BigDecimal previousQuantity, BigDecimal newQuantity,
                              Integer transactionId, Integer performedBy, String remarks)
            throws SQLException {
        if (quantity == null || quantity.signum() <= 0) {
            return;
        }
        String sql = """
                INSERT INTO inventory_movements
                    (item_type, apparatus_item_id, reagent_id, movement_type, quantity,
                     previous_quantity, new_quantity, transaction_id, performed_by, remarks)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, itemType);
            setNullableInt(statement, 2, apparatusItemId);
            setNullableInt(statement, 3, reagentId);
            statement.setString(4, movementType);
            statement.setBigDecimal(5, quantity);
            statement.setBigDecimal(6, previousQuantity);
            statement.setBigDecimal(7, newQuantity);
            setNullableInt(statement, 8, transactionId);
            setNullableInt(statement, 9, performedBy);
            if (remarks == null || remarks.isBlank()) {
                statement.setNull(10, Types.VARCHAR);
            } else {
                statement.setString(10,
                        remarks.length() > 255 ? remarks.substring(0, 255) : remarks);
            }
            statement.executeUpdate();
        }
    }

    private static void setNullableInt(PreparedStatement statement, int index, Integer value)
            throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.INTEGER);
        } else {
            statement.setInt(index, value);
        }
    }
}
