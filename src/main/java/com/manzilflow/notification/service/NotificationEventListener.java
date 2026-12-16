package com.manzilflow.notification.service;

import com.manzilflow.notification.event.NotificationRequestedEvent;
import com.manzilflow.customer.event.SensitiveSmsRequestedEvent;
import com.manzilflow.customer.event.SensitiveEmailRequestedEvent;
import com.manzilflow.notification.event.HtmlEmailRequestedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class NotificationEventListener {

    private static final Logger logger = LoggerFactory.getLogger(NotificationEventListener.class);
    private final NotificationService notificationService;
    private final OtpEmailResolver otpEmailResolver;
    private final EmailOutboxService outbox;

    public NotificationEventListener(NotificationService notificationService,
                                     OtpEmailResolver otpEmailResolver,
                                     EmailOutboxService outbox) {
        this.notificationService = notificationService;
        this.otpEmailResolver = otpEmailResolver;
        this.outbox = outbox;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotificationRequested(NotificationRequestedEvent event) {
        notificationService.deliver(event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSensitiveSmsRequested(SensitiveSmsRequestedEvent event) {
        try {
            var email = otpEmailResolver.emailFor(event.eventType(), event.phoneNumber());
            if (email.isPresent()) {
                try {
                    notificationService.deliverSensitiveEmail(email.get(), event.message());
                    return;
                } catch (RuntimeException emailFailure) {
                    logger.warn("event=sensitive_sms.email_failed_fallback type={} errorType={}",
                            event.eventType(), emailFailure.getClass().getSimpleName());
                }
            }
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
            var mail = com.manzilflow.notification.template.EmailTemplates.otp(event.message());
            queue(event.eventType(), event.email(), mail.subject(), mail.text(), mail.html(),
                    java.time.Duration.ofMinutes(9), exception);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onHtmlEmailRequested(HtmlEmailRequestedEvent event) {
        try {
            notificationService.deliverHtmlEmail(
                    event.to(), event.subject(), event.text(), event.html());
        } catch (RuntimeException exception) {
            logger.error("event=html_email.failed type={} errorType={}",
                    event.eventType(), exception.getClass().getSimpleName());
            queue(event.eventType(), event.to(), event.subject(), event.text(), event.html(),
                    java.time.Duration.ofHours(1), exception);
        }
    }

    private void queue(String type, String to, String subject, String text, String html,
                       java.time.Duration validFor, RuntimeException cause) {
        try {
            outbox.enqueue(type, to, subject, text, html, validFor, cause.getClass().getSimpleName());
        } catch (RuntimeException ignored) {
            // retry bookkeeping must never hide the original failure
        }
    }
}
