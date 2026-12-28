package com.chemlab.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * Result of the laboratory clearance check for one borrower.
 *
 * <p>Every count and balance is read from live records when the check runs.
 * {@link #reasons()} is derived from them and is empty only when nothing at all
 * is outstanding, so the screen can never show "Cleared" next to an unpaid
 * obligation.</p>
 */
public record ClearanceSummary(
        int borrowerId,
        String borrowerName,
        String borrowerIdNumber,
        int outstandingUnits,
        int outstandingLoans,
        int overdueTransactions,
        int unresolvedDamageReports,
        int overdueFineCount,
        BigDecimal overdueFineBalance,
        int damageFineCount,
        BigDecimal damageFineBalance,
        int unreleasedRequests,
        List<String> reasons) {

    public ClearanceSummary {
        borrowerName = borrowerName == null || borrowerName.isBlank()
                ? "Borrower #" + borrowerId : borrowerName;
        reasons = List.copyOf(reasons);
        overdueFineBalance = money(overdueFineBalance);
        damageFineBalance = money(damageFineBalance);
    }

    /** True only when every blocking condition is zero. */
    public boolean cleared() {
        return reasons.isEmpty();
    }

    /** Total of the unpaid overdue and damage fines. */
    public BigDecimal outstandingFines() {
        return overdueFineBalance.add(damageFineBalance);
    }

    public String statusLabel() {
        return cleared() ? "Cleared" : "Not cleared";
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
