package com.chemlab.model;

import java.math.BigDecimal;

/** Current configurable fine policy. */
public record FineSettings(BigDecimal overdueRatePerDay, String updatedBy,
                           java.time.LocalDateTime updatedAt) {
}
