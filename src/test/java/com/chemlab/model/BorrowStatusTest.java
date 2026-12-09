package com.chemlab.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BorrowStatusTest {

    @Test
    void pendingAndApprovedAreOpenButNotActive() {
        assertTrue(BorrowStatus.PENDING.isOpen());
        assertFalse(BorrowStatus.PENDING.isActive());
        assertTrue(BorrowStatus.APPROVED.isOpen());
        assertFalse(BorrowStatus.APPROVED.isActive());
        assertFalse(BorrowStatus.PENDING.isFinal());
    }

    @Test
    void releasedStatusesAreActiveAndOpen() {
        assertTrue(BorrowStatus.BORROWED.isActive());
        assertTrue(BorrowStatus.PARTIALLY_RETURNED.isActive());
        assertTrue(BorrowStatus.BORROWED.isOpen());
        assertFalse(BorrowStatus.BORROWED.isFinal());
    }

    @Test
    void closedStatusesAreFinalNotOpen() {
        for (BorrowStatus status : new BorrowStatus[]{
                BorrowStatus.REJECTED, BorrowStatus.RETURNED, BorrowStatus.CANCELLED}) {
            assertTrue(status.isFinal());
            assertFalse(status.isOpen());
            assertFalse(status.isActive());
        }
    }

    @Test
    void labelsAreReadable() {
        assertEquals("Partially returned", BorrowStatus.PARTIALLY_RETURNED.label());
        assertEquals("Pending", BorrowStatus.PENDING.toString());
    }
}
