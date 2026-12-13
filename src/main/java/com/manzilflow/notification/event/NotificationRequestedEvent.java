package com.manzilflow.notification.event;

public record NotificationRequestedEvent(
        String eventKey,
        String email,
        String phone,
        String subject,
        String message,
        String relatedType,
        Long relatedId
) {
    public NotificationRequestedEvent(String eventKey, String email, String phone,
                                     String subject, String message) {
        this(eventKey, email, phone, subject, message, null, null);
    }
}
