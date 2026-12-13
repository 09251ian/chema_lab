package com.chemlab.model;

/** The three reasons a fine can be issued. */
public enum FineType {
    OVERDUE("Overdue"),
    DAMAGED("Damaged"),
    BROKEN("Broken");

    private final String label;

    FineType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static FineType fromDamage(String damageType) {
        return "BROKEN".equals(damageType) ? BROKEN : DAMAGED;
    }

    @Override
    public String toString() {
        return label;
    }
}
