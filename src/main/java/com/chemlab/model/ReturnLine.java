package com.chemlab.model;

import java.math.BigDecimal;

/** One inspected line submitted from the returns screen. */
public record ReturnLine(
        int detailId,
        BigDecimal quantity,
        ReturnCondition condition,
        String remarks) {

    public BigDecimal safeQuantity() {
        return quantity == null ? BigDecimal.ZERO : quantity;
    }
}
