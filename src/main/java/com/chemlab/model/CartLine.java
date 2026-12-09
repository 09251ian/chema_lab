package com.chemlab.model;

import java.math.BigDecimal;

/**
 * One item in the borrowing cart. {@code available} is the stock snapshot shown
 * when the item was added; the DAO re-reads the live row under a lock before it
 * saves anything.
 */
public record CartLine(
        String itemType,
        int itemId,
        String name,
        String unit,
        BigDecimal quantity,
        BigDecimal available) {

    public static CartLine apparatus(int itemId, String name, int quantity, int available) {
        return new CartLine("APPARATUS", itemId, name, null,
                BigDecimal.valueOf(quantity), BigDecimal.valueOf(available));
    }

    public static CartLine reagent(int itemId, String name, String unit,
                                   BigDecimal quantity, BigDecimal available) {
        return new CartLine("REAGENT", itemId, name, unit, quantity, available);
    }

    public boolean apparatus() {
        return "APPARATUS".equals(itemType);
    }

    /** Stable key used to stop the same item appearing twice in one cart. */
    public String key() {
        return itemType + ":" + itemId;
    }

    public BigDecimal safeQuantity() {
        return quantity == null ? BigDecimal.ZERO : quantity;
    }

    public BigDecimal safeAvailable() {
        return available == null ? BigDecimal.ZERO : available;
    }

    public CartLine withQuantity(BigDecimal newQuantity) {
        return new CartLine(itemType, itemId, name, unit, newQuantity, available);
    }

    public String quantityText() {
        return safeQuantity().stripTrailingZeros().toPlainString()
                + (unit == null ? "" : " " + unit);
    }
}
