package com.manzilflow.notification.dto;

import java.time.Instant;

import com.manzilflow.notification.entity.InAppNotification;

public record InAppNotificationResponse(
        Long id,
        String title,
        String message,
        String relatedType,
        Long relatedId,
        Instant createdAt,
        Instant readAt
) {
    public static InAppNotificationResponse from(InAppNotification notification) {
        return new InAppNotificationResponse(
                notification.getId(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getRelatedType(),
                notification.getRelatedId(),
                notification.getCreatedAt(),
                notification.getReadAt());
    }
}
