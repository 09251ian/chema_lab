package com.chemlab.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** One fine owed by a borrower, with live payment totals. */
public record Fine(
        int id,
        int borrowerId,
        String borrowerName,
        String borrowerIdNumber,
        String itemName,
        Integer transactionId,
        String transactionNumber,
        FineType type,
        String description,
        BigDecimal amount,
        BigDecimal amountPaid,
        FineStatus status,
        LocalDateTime issuedAt,
        String assessedBy,
        Integer damageReportId,
        String waiverReason,
        LocalDate paymentDeadline,
        boolean archived) {

    public Fine {
        amount = amount == null ? BigDecimal.ZERO : amount;
        amountPaid = amountPaid == null ? BigDecimal.ZERO : amountPaid;
    }

    public BigDecimal balance() {
        if (status == FineStatus.WAIVED) {
            return BigDecimal.ZERO;
        }
        BigDecimal remaining = amount.subtract(amountPaid);
        return remaining.signum() < 0 ? BigDecimal.ZERO : remaining;
    }

    public String transactionLabel() {
        return transactionNumber == null || transactionNumber.isBlank()
                ? (transactionId == null ? "" : "#" + transactionId)
                : transactionNumber;
    }
}
