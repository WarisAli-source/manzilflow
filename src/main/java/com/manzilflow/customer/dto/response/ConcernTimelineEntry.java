package com.manzilflow.customer.dto.response;

import java.time.Instant;

import com.manzilflow.customer.entity.CustomerConcernHistory;

public record ConcernTimelineEntry(
        Long id,
        String eventType,
        String actorType,
        String oldStatus,
        String newStatus,
        String message,
        Instant occurredAt
) {
    public static ConcernTimelineEntry from(CustomerConcernHistory event) {
        return new ConcernTimelineEntry(event.getId(), event.getEventType().name(),
                event.getActorType().name(),
                event.getOldStatus() == null ? null : event.getOldStatus().name(),
                event.getNewStatus() == null ? null : event.getNewStatus().name(),
                event.getMessage(), event.getOccurredAt());
    }
}
