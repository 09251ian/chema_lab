package com.chemlab.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ReagentTest {

    private static Reagent reagent(BigDecimal quantity, LocalDate expiration,
                                   BigDecimal minStock, boolean contaminated, boolean archived) {
        return new Reagent(1, "Test reagent", "TR", "1 M", quantity, "mL",
                expiration, minStock, contaminated, null, archived);
    }

    private static Reagent normal(BigDecimal quantity) {
        return reagent(quantity, LocalDate.now().plusYears(1), new BigDecimal("10"),
                false, false);
    }

    @Test
    void usableReagentHasNoLockoutReason() {
        Reagent reagent = normal(new BigDecimal("250"));
        assertEquals("OK", reagent.status());
        assertNull(reagent.lockoutReason());
    }

    @Test
    void quantityBelowMinimumIsLowStockButStillDispensable() {
        Reagent reagent = reagent(new BigDecimal("5"), LocalDate.now().plusYears(1),
                new BigDecimal("10"), false, false);
        assertEquals("Low stock", reagent.status());
        assertNull(reagent.lockoutReason());
    }

    @Test
    void quantityEqualToMinimumIsNotLowStock() {
        Reagent reagent = reagent(new BigDecimal("10"), LocalDate.now().plusYears(1),
                new BigDecimal("10"), false, false);
        assertEquals("OK", reagent.status());
    }

    @Test
    void emptyContainerIsLockedOut() {
        Reagent reagent = normal(BigDecimal.ZERO);
        assertEquals("Empty", reagent.status());
        assertNotNull(reagent.lockoutReason());
    }

    @Test
    void expiredReagentIsLockedOut() {
        Reagent reagent = reagent(new BigDecimal("250"), LocalDate.now().minusDays(1),
                BigDecimal.ZERO, false, false);
        assertEquals("Expired", reagent.status());
        assertNotNull(reagent.lockoutReason());
    }

    @Test
    void reagentExpiringTodayIsStillDispensable() {
        // Expiry means strictly before today; the reagent is usable through its date.
        Reagent reagent = reagent(new BigDecimal("250"), LocalDate.now(),
                BigDecimal.ZERO, false, false);
        assertEquals("OK", reagent.status());
        assertNull(reagent.lockoutReason());
    }

    @Test
    void contaminationOutranksExpiryAndEmpty() {
        Reagent reagent = reagent(BigDecimal.ZERO, LocalDate.now().minusYears(1),
                BigDecimal.ZERO, true, false);
        assertEquals("Contaminated", reagent.status());
        assertNotNull(reagent.lockoutReason());
    }

    @Test
    void archivedReagentIsLockedOutEvenWhenStockLooksFine() {
        Reagent reagent = reagent(new BigDecimal("250"), LocalDate.now().plusYears(1),
                BigDecimal.ZERO, false, true);
        assertEquals("Archived", reagent.status());
        assertNotNull(reagent.lockoutReason());
    }

    @Test
    void missingExpirationDateDoesNotLockOut() {
        Reagent reagent = reagent(new BigDecimal("250"), null, BigDecimal.ZERO, false, false);
        assertEquals("OK", reagent.status());
        assertNull(reagent.lockoutReason());
    }
}
