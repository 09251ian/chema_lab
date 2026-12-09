package com.chemlab.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApparatusItemTest {

    private static ApparatusItem item(ApparatusCondition condition, int available,
                                      boolean archived) {
        return new ApparatusItem(1, "Beaker", "Beakers", null, "250 mL",
                condition, 10, available, 10 - available, archived);
    }

    @Test
    void intactAvailableItemCanBeBorrowed() {
        assertNull(item(ApparatusCondition.INTACT, 5, false).lockoutReason());
    }

    @Test
    void brokenItemIsCondemned() {
        assertNotNull(item(ApparatusCondition.BROKEN, 0, false).lockoutReason());
    }

    @Test
    void chippedItemFollowsLabPolicyAndIsNotBlockedInCode() {
        assertNull(item(ApparatusCondition.CHIPPED_CRACKED, 5, false).lockoutReason());
    }

    @Test
    void itemWithNoAvailableUnitsIsBlocked() {
        assertNotNull(item(ApparatusCondition.INTACT, 0, false).lockoutReason());
    }

    @Test
    void archivedItemIsBlockedEvenWithStock() {
        assertNotNull(item(ApparatusCondition.INTACT, 5, true).lockoutReason());
    }

    @Test
    void underRepairItemCannotBeBorrowed() {
        assertNotNull(item(ApparatusCondition.UNDER_REPAIR, 5, false).lockoutReason());
    }

    @Test
    void condemnedItemCannotBeBorrowed() {
        assertNotNull(item(ApparatusCondition.CONDEMNED, 5, false).lockoutReason());
    }

    @Test
    void unavailableUnitsAreWhatIsNeitherAvailableNorBorrowed() {
        ApparatusItem record = new ApparatusItem(1, "Beaker", "Beakers", null, "250 mL",
                ApparatusCondition.INTACT, 10, 6, 2, false);
        assertEquals(2, record.unavailable());
    }

    @Test
    void unusableConditionsReportThemselvesAsNotUsable() {
        assertTrue(ApparatusCondition.INTACT.isUsable());
        assertTrue(ApparatusCondition.CHIPPED_CRACKED.isUsable());
        assertFalse(ApparatusCondition.BROKEN.isUsable());
        assertFalse(ApparatusCondition.UNDER_REPAIR.isUsable());
        assertFalse(ApparatusCondition.CONDEMNED.isUsable());
    }
}
