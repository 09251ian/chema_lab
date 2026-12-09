package com.chemlab.model;

import java.util.List;

/** Result of the laboratory clearance check for one borrower. */
public record ClearanceSummary(boolean cleared, List<String> reasons) {

    public ClearanceSummary {
        reasons = List.copyOf(reasons);
    }

    public String statusLabel() {
        return cleared ? "Cleared" : "Not cleared";
    }
}
