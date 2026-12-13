package com.chemlab.model;

/** Lifecycle of a fine. Paid and waived fines no longer block clearance. */
public enum FineStatus {
    UNPAID("Unpaid"),
    PARTIALLY_PAID("Partially Paid"),
    PAID("Paid"),
    WAIVED("Waived");

    private final String label;

    FineStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean blocksClearance() {
        return this == UNPAID || this == PARTIALLY_PAID;
    }

    @Override
    public String toString() {
        return label;
    }
}
