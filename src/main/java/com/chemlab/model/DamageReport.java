package com.chemlab.model;

import java.time.LocalDateTime;

/** One damage, breakage or loss entry, used by the inspection screen and reports. */
public record DamageReport(
        int id,
        String transactionNumber,
        String itemName,
        int quantity,
        String damageType,
        String notes,
        String reportedBy,
        LocalDateTime reportedAt,
        boolean settled) {

    public String statusLabel() {
        return settled ? "Settled" : "Open";
    }
}
