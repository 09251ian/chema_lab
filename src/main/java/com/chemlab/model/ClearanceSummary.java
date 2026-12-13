package com.chemlab.model;

import java.math.BigDecimal;
import java.util.List;

/** Result of the laboratory clearance check for one borrower. */
public record ClearanceSummary(boolean cleared, List<String> reasons,
                               BigDecimal outstandingFines) {

    public ClearanceSummary {
        reasons = List.copyOf(reasons);
        outstandingFines = outstandingFines == null ? BigDecimal.ZERO : outstandingFines;
    }

    public String statusLabel() {
        return cleared ? "Cleared" : "Not cleared";
    }
}
