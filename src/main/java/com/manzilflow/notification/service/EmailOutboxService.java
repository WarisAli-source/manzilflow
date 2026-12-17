package com.manzilflow.notification.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.manzilflow.common.exception.ResourceNotFoundException;
import com.manzilflow.notification.entity.EmailOutbox;
import com.manzilflow.notification.repository.EmailOutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Keeps failed emails and retries them with a growing delay. Sign-in codes expire after 10 minutes. */
@Service
public class EmailOutboxService {

    private static final Logger logger = LoggerFactory.getLogger(EmailOutboxService.class);
    private static final int MAX_ATTEMPTS = 5;

    private final EmailOutboxRepository repository;
    private final NotificationService notificationService;

    public EmailOutboxService(EmailOutboxRepository repository,
                              NotificationService notificationService) {
        this.repository = repository;
        this.notificationService = notificationService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void enqueue(String eventType, String to, String subject, String text, String html,
                        Duration validFor, String error) {
        EmailOutbox row = new EmailOutbox();
        row.setEventType(eventType);
        row.setToAddress(to);
        row.setSubject(subject);
        row.setTextBody(text);
        row.setHtmlBody(html);
        row.setAttempts(1);
        row.setLastError(error);
        row.setNextAttemptAt(Instant.now().plusSeconds(60));
        row.setExpiresAt(Instant.now().plus(validFor));
        repository.save(row);
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 90_000)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void retryDue() {
        Instant now = Instant.now();
        List<EmailOutbox> due = repository
                .findTop20ByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc("PENDING", now);
        for (EmailOutbox row : due) {
            if (row.getExpiresAt().isBefore(now)) {
                row.setStatus("EXPIRED");
                continue;
            }
            try {
                notificationService.deliverHtmlEmail(row.getToAddress(), row.getSubject(),
                        row.getTextBody(), row.getHtmlBody());
                row.setStatus("SENT");
                row.setSentAt(now);
                row.setLastError(null);
            } catch (RuntimeException exception) {
                row.setAttempts(row.getAttempts() + 1);
                row.setLastError(exception.getClass().getSimpleName());
                if (row.getAttempts() >= MAX_ATTEMPTS) {
                    row.setStatus("FAILED");
                } else {
                    row.setNextAttemptAt(now.plusSeconds(60L * row.getAttempts() * row.getAttempts()));
                }
                logger.warn("event=email_outbox.retry_failed id={} attempts={} errorType={}",
                        row.getId(), row.getAttempts(), exception.getClass().getSimpleName());
            }
        }
    }

    @Transactional(readOnly = true)
    public List<EmailOutbox> recent() {
        return repository.findTop100ByOrderByIdDesc();
    }

    /** Puts a failed or expired email back in the queue for another round of retries. */
    @Transactional
    public void requeue(Long id) {
        EmailOutbox row = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Email not found"));
        if ("SENT".equals(row.getStatus())) {
            return;
        }
        row.setStatus("PENDING");
        row.setAttempts(0);
        row.setNextAttemptAt(Instant.now());
        row.setExpiresAt(Instant.now().plus(Duration.ofHours(1)));
    }
}
