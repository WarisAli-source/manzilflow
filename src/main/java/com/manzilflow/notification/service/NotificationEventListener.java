package com.manzilflow.notification.service;

import com.manzilflow.notification.event.NotificationRequestedEvent;
import com.manzilflow.customer.event.SensitiveSmsRequestedEvent;
import com.manzilflow.customer.event.SensitiveEmailRequestedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class NotificationEventListener {

    private static final Logger logger = LoggerFactory.getLogger(NotificationEventListener.class);
    private final NotificationService notificationService;

    public NotificationEventListener(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotificationRequested(NotificationRequestedEvent event) {
        notificationService.deliver(event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSensitiveSmsRequested(SensitiveSmsRequestedEvent event) {
        try {
            notificationService.deliverSensitiveSms(event.phoneNumber(), event.message());
        } catch (RuntimeException exception) {
            logger.error("event=sensitive_sms.failed type={} errorType={}",
                    event.eventType(), exception.getClass().getSimpleName());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSensitiveEmailRequested(SensitiveEmailRequestedEvent event) {
        try {
            notificationService.deliverSensitiveEmail(event.email(), event.message());
        } catch (RuntimeException exception) {
            logger.error("event=sensitive_email.failed type={} errorType={}",
                    event.eventType(), exception.getClass().getSimpleName());
        }
    }
}
