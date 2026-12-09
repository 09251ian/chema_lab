package com.chemlab.model;

import java.time.LocalDateTime;

/** One row of the dashboard activity feed, joined with the acting user. */
public record ActivityEntry(
        String action,
        String entityType,
        Integer entityId,
        String actor,
        LocalDateTime at) {
}
