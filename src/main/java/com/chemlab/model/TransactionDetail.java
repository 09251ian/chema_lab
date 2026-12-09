package com.chemlab.model;

import java.math.BigDecimal;

/** One requested/released line of a borrowing transaction. */
public record TransactionDetail(
        int id,
        int transactionId,
        String transactionNumber,
        String itemType,
        int itemId,
        String name,
        BigDecimal quantity,
        BigDecimal quantityReturned,
        String unit,
        String conditionOnReturn) {

    public boolean apparatus() {
        return "APPARATUS".equals(itemType);
    }

    /** Released quantity minus everything already returned, never negative. */
    public BigDecimal outstanding() {
        BigDecimal quantityValue = quantity == null ? BigDecimal.ZERO : quantity;
        BigDecimal returnedValue = quantityReturned == null ? BigDecimal.ZERO : quantityReturned;
        BigDecimal remaining = quantityValue.subtract(returnedValue);
        return remaining.signum() < 0 ? BigDecimal.ZERO : remaining;
    }

    /** Quantity with the unit appended for display. */
    public String quantityText() {
        return text(quantity) + (unit == null ? "" : " " + unit);
    }

    public String outstandingText() {
        return text(outstanding()) + (unit == null ? "" : " " + unit);
    }

    public String typeLabel() {
        return apparatus() ? "Apparatus" : "Reagent";
    }

    private static String text(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }
}
