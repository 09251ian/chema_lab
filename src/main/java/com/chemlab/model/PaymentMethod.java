package com.chemlab.model;

/** Supported settlement methods. */
public enum PaymentMethod {
    CASH("Cash"),
    OTHER("Other");

    private final String label;

    PaymentMethod(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    @Override
    public String toString() {
        return label;
    }
}
