package com.chemlab.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CartLineTest {

    @Test
    void keysSeparateApparatusFromReagents() {
        CartLine apparatus = CartLine.apparatus(1, "Beaker", 1, 5);
        CartLine reagent = CartLine.reagent(1, "Ethanol", "L", BigDecimal.ONE, BigDecimal.TEN);
        assertEquals("APPARATUS:1", apparatus.key());
        assertEquals("REAGENT:1", reagent.key());
        assertTrue(apparatus.apparatus());
        assertFalse(reagent.apparatus());
    }

    @Test
    void quantityChangeKeepsTheStockSnapshot() {
        CartLine line = CartLine.apparatus(3, "Pipette", 1, 6);
        CartLine updated = line.withQuantity(BigDecimal.valueOf(4));
        assertEquals(new BigDecimal("4"), updated.quantity());
        assertEquals(new BigDecimal("6"), updated.available());
        assertEquals("APPARATUS:3", updated.key());
    }

    @Test
    void textIncludesUnitOnlyForReagents() {
        assertEquals("2", CartLine.apparatus(1, "Beaker", 2, 5).quantityText());
        assertEquals("25 mL",
                CartLine.reagent(1, "Acid", "mL", new BigDecimal("25"), BigDecimal.TEN)
                        .quantityText());
    }

    @Test
    void nullQuantityReadsAsZeroRatherThanCrashing() {
        CartLine line = new CartLine("APPARATUS", 1, "Beaker", null, null, null);
        assertEquals(BigDecimal.ZERO, line.safeQuantity());
        assertEquals(BigDecimal.ZERO, line.safeAvailable());
    }
}
