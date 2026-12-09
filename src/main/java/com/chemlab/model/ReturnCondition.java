package com.chemlab.model;

/**
 * Outcome recorded when a technician inspects returned apparatus. {@link #MISSING}
 * is not an apparatus condition: the unit never came back, so it is recorded in the
 * damage ledger and stays unavailable.
 */
public enum ReturnCondition {
    INTACT("Intact", true),
    CHIPPED_CRACKED("Chipped / Cracked", true),
    BROKEN("Broken", false),
    UNDER_REPAIR("Under repair", false),
    CONDEMNED("Condemned", false),
    MISSING("Missing", false);

    private final String label;
    private final boolean restorable;

    ReturnCondition(String label, boolean restorable) {
        this.label = label;
        this.restorable = restorable;
    }

    public String label() {
        return label;
    }

    /** Whether the returned units go back into available stock. */
    public boolean restorable() {
        return restorable;
    }

    /** The matching apparatus condition, or null for a missing unit. */
    public ApparatusCondition apparatusCondition() {
        return this == MISSING ? null : ApparatusCondition.valueOf(name());
    }

    @Override
    public String toString() {
        return label;
    }
}
