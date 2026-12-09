package com.chemlab.model;

/** Physical condition of apparatus, used by the safety lockout rules. */
public enum ApparatusCondition {
    INTACT("Intact"),
    CHIPPED_CRACKED("Chipped / Cracked"),
    BROKEN("Broken"),
    UNDER_REPAIR("Under repair"),
    CONDEMNED("Condemned");

    private final String label;

    ApparatusCondition(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /**
     * Only intact and chipped/cracked units may leave the laboratory. The lab
     * policy accepts chipped glassware for non-critical work, so it stays usable.
     */
    public boolean isUsable() {
        return this == INTACT || this == CHIPPED_CRACKED;
    }

    @Override
    public String toString() {
        return label;
    }
}
