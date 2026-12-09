package com.chemlab.model;

/**
 * Statuses of a borrowing transaction. The database ENUM holds exactly these
 * values; transitions are enforced by {@code BorrowDao}.
 */
public enum BorrowStatus {
    PENDING("Pending"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    BORROWED("Borrowed"),
    PARTIALLY_RETURNED("Partially returned"),
    RETURNED("Returned"),
    CANCELLED("Cancelled");

    private final String label;

    BorrowStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Released items are still with the borrower. */
    public boolean isActive() {
        return this == BORROWED || this == PARTIALLY_RETURNED;
    }

    /** The request still needs work from either the borrower or the staff. */
    public boolean isOpen() {
        return this == PENDING || this == APPROVED || isActive();
    }

    /** No further action is possible. */
    public boolean isFinal() {
        return this == REJECTED || this == RETURNED || this == CANCELLED;
    }

    @Override
    public String toString() {
        return label;
    }
}
