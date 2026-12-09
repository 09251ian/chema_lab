package com.chemlab.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/** One borrowing transaction with the joined borrower, reviewer and releaser names. */
public record BorrowTransaction(
        int id,
        String number,
        int borrowerId,
        String borrowerName,
        String borrowerContactNumber,
        String borrowerIdNumber,
        BorrowStatus status,
        LocalDateTime requestedAt,
        String reviewerName,
        LocalDateTime reviewedAt,
        String releaserName,
        LocalDateTime releaseDate,
        LocalDate expectedReturnDate,
        String remarks,
        int lineCount,
        BigDecimal outstandingUnits) {

    /** Whole days past the expected return date, or 0 when not overdue. */
    public long daysOverdue() {
        if (!status.isActive() || expectedReturnDate == null) {
            return 0;
        }
        return Math.max(0, ChronoUnit.DAYS.between(expectedReturnDate, LocalDate.now()));
    }

    public boolean overdue() {
        return daysOverdue() > 0;
    }

    /** Status shown in the tables: an active loan past its due date reads Overdue. */
    public String displayStatus() {
        return overdue() ? "Overdue" : status.label();
    }
}
