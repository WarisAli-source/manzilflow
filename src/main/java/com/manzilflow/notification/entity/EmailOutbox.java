package com.manzilflow.notification.entity;

import java.time.Instant;

import com.manzilflow.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** An email whose first send failed, kept so it can be retried and shown to the super admin. */
@Getter
@Setter
@Entity
@Table(name = "email_outbox")
public class EmailOutbox extends BaseEntity {
    @Column(name = "event_type", nullable = false, length = 60) private String eventType;
    @Column(name = "to_address", nullable = false, length = 320) private String toAddress;
    @Column(nullable = false, length = 300) private String subject;
    @Column(name = "text_body", nullable = false, columnDefinition = "TEXT") private String textBody;
    @Column(name = "html_body", columnDefinition = "TEXT") private String htmlBody;
    @Column(nullable = false, length = 12) private String status = "PENDING";
    @Column(nullable = false) private int attempts;
    @Column(name = "last_error", length = 100) private String lastError;
    @Column(name = "next_attempt_at", nullable = false) private Instant nextAttemptAt;
    @Column(name = "expires_at", nullable = false) private Instant expiresAt;
    @Column(name = "sent_at") private Instant sentAt;
}
