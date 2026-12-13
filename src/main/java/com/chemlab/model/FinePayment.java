package com.chemlab.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** An append-only settlement payment. */
public record FinePayment(
        int id,
        int fineId,
        String borrowerName,
        String itemName,
        FineType fineType,
        BigDecimal amount,
        PaymentMethod method,
        LocalDate paymentDate,
        String referenceNo,
        BigDecimal balanceAfter,
        String receivedBy,
        String remarks,
        LocalDateTime recordedAt) {
}
