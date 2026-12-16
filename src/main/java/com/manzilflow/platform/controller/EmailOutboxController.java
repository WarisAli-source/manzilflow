package com.manzilflow.platform.controller;

import java.time.Instant;
import java.util.List;

import com.manzilflow.notification.service.EmailOutboxService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Super admin view of emails that failed to send, without their bodies (which can hold codes). */
@RestController
@RequestMapping("/api/v1/platform/email-outbox")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class EmailOutboxController {

    public record Row(Long id, String eventType, String to, String subject, String status,
                      int attempts, String lastError, Instant createdAt, Instant sentAt) {}

    private final EmailOutboxService service;

    public EmailOutboxController(EmailOutboxService service) {
        this.service = service;
    }

    @GetMapping
    public List<Row> recent() {
        return service.recent().stream().map(r -> new Row(r.getId(), r.getEventType(),
                r.getToAddress(), r.getSubject(), r.getStatus(), r.getAttempts(),
                r.getLastError(), r.getCreatedAt(), r.getSentAt())).toList();
    }

    @PostMapping("/{id}/retry")
    public ResponseEntity<Void> retry(@PathVariable Long id) {
        service.requeue(id);
        return ResponseEntity.noContent().build();
    }
}
