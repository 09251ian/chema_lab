package com.chemlab.model;

/** One apparatus record from the apparatus_items table. */
public record ApparatusItem(
        int id,
        String name,
        String category,
        String description,
        String capacity,
        ApparatusCondition condition,
        int total,
        int available,
        int borrowed,
        boolean archived) {

    /** Units that exist but cannot be borrowed: damaged, under repair or condemned. */
    public int unavailable() {
        return Math.max(0, total - available - borrowed);
    }

    /** Why this record cannot be borrowed right now, or null when it can be. */
    public String lockoutReason() {
        if (archived) {
            return "This item is archived.";
        }
        if (condition != null && !condition.isUsable()) {
            return switch (condition) {
                case BROKEN -> "Broken apparatus is condemned and cannot be borrowed.";
                case UNDER_REPAIR -> "This apparatus is under repair and cannot be borrowed.";
                case CONDEMNED -> "This apparatus is condemned and cannot be borrowed.";
                default -> "This apparatus is unavailable.";
            };
        }
        if (available <= 0) {
            return "No units are available right now.";
        }
        return null;
    }
}
