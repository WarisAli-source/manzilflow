CREATE TABLE email_outbox (
    id BIGSERIAL PRIMARY KEY, event_type VARCHAR(60) NOT NULL, to_address VARCHAR(320) NOT NULL,
    subject VARCHAR(300) NOT NULL, text_body TEXT NOT NULL, html_body TEXT,
    status VARCHAR(12) NOT NULL, attempts INTEGER NOT NULL DEFAULT 0, last_error VARCHAR(100),
    next_attempt_at TIMESTAMP NOT NULL, expires_at TIMESTAMP NOT NULL, sent_at TIMESTAMP,
    created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL);
CREATE INDEX idx_email_outbox_due ON email_outbox(status, next_attempt_at);
