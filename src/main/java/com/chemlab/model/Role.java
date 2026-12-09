package com.chemlab.model;

/** System roles from the development plan. */
public enum Role {
    ADMIN("Administrator"),
    TECHNICIAN("Laboratory Technician"),
    STUDENT("Student"),
    INSTRUCTOR("Instructor / Faculty");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Staff may review requests, release items and change inventory. */
    public boolean isStaff() {
        return this == ADMIN || this == TECHNICIAN;
    }

    @Override
    public String toString() {
        return label;
    }
}
