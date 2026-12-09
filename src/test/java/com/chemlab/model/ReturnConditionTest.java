package com.chemlab.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReturnConditionTest {

    @Test
    void intactAndChippedUnitsReturnToStock() {
        assertTrue(ReturnCondition.INTACT.restorable());
        assertTrue(ReturnCondition.CHIPPED_CRACKED.restorable());
    }

    @Test
    void brokenRepairCondemnedAndMissingStayUnavailable() {
        for (ReturnCondition condition : new ReturnCondition[]{
                ReturnCondition.BROKEN, ReturnCondition.UNDER_REPAIR,
                ReturnCondition.CONDEMNED, ReturnCondition.MISSING}) {
            assertFalse(condition.restorable());
        }
    }

    @Test
    void missingHasNoApparatusCondition() {
        assertNull(ReturnCondition.MISSING.apparatusCondition());
    }

    @Test
    void everyReturnedUnitMapsToACondition() {
        assertEquals(ApparatusCondition.CHIPPED_CRACKED,
                ReturnCondition.CHIPPED_CRACKED.apparatusCondition());
        assertEquals(ApparatusCondition.UNDER_REPAIR,
                ReturnCondition.UNDER_REPAIR.apparatusCondition());
        assertEquals(ApparatusCondition.CONDEMNED,
                ReturnCondition.CONDEMNED.apparatusCondition());
    }
}
