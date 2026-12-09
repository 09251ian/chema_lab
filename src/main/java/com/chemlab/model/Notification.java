package com.chemlab.model;

import java.time.LocalDateTime;

/** One stored in-app notification. */
public record Notification(
        int id,
        String title,
        String message,
        String category,
        Integer transactionId,
        boolean read,
        LocalDateTime createdAt) {

    public String statusLabel() {
        return read ? "Read" : "New";
    }
}
