package com.chemlab.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One reagent record from the reagents table. */
public record Reagent(
        int id,
        String name,
        String formula,
        String concentration,
        BigDecimal quantity,
        String unit,
        LocalDate expiration,
        BigDecimal minStock,
        boolean contaminated,
        String storageNotes,
        boolean archived) {

    /** Derived monitoring status used by the inventory table and lockout rules. */
    public String status() {
        if (archived) {
            return "Archived";
        }
        if (contaminated) {
            return "Contaminated";
        }
        if (quantity.signum() <= 0) {
            return "Empty";
        }
        if (expiration != null && expiration.isBefore(LocalDate.now())) {
            return "Expired";
        }
        if (quantity.compareTo(minStock) < 0) {
            return "Low stock";
        }
        return "OK";
    }

    /** Why this reagent cannot be dispensed, or null when it can. */
    public String lockoutReason() {
        if (archived) {
            return "This reagent is archived.";
        }
        if (contaminated) {
            return "Contaminated reagent cannot be dispensed.";
        }
        if (quantity.signum() <= 0) {
            return "The container is empty.";
        }
        if (expiration != null && expiration.isBefore(LocalDate.now())) {
            return "Expired reagent cannot be dispensed.";
        }
        return null;
    }
}
