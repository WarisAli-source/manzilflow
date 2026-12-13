CREATE TABLE in_app_notifications (
    id BIGSERIAL PRIMARY KEY,
    recipient_user_id BIGINT REFERENCES users(id),
    recipient_customer_id BIGINT REFERENCES customers(id),
    title VARCHAR(255) NOT NULL,
    message TEXT NOT NULL,
    related_type VARCHAR(50),
    related_id BIGINT,
    created_at TIMESTAMP NOT NULL,
    read_at TIMESTAMP,
    CONSTRAINT ck_in_app_notification_recipient
        CHECK ((recipient_user_id IS NOT NULL AND recipient_customer_id IS NULL)
            OR (recipient_user_id IS NULL AND recipient_customer_id IS NOT NULL))
);

CREATE INDEX idx_in_app_notifications_user_created
    ON in_app_notifications(recipient_user_id, created_at DESC);
CREATE INDEX idx_in_app_notifications_customer_created
    ON in_app_notifications(recipient_customer_id, created_at DESC);

CREATE TABLE customer_returns (
    id BIGSERIAL PRIMARY KEY,
    shipment_id BIGINT NOT NULL UNIQUE REFERENCES shipments(id),
    customer_id BIGINT NOT NULL REFERENCES customers(id),
    reason VARCHAR(20) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    status VARCHAR(20) NOT NULL,
    company_note VARCHAR(2000),
    reviewed_by_user_id BIGINT REFERENCES users(id),
    received_by_user_id BIGINT REFERENCES users(id),
    received_at TIMESTAMP,
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_customer_returns_status_created
    ON customer_returns(status, created_at DESC);

CREATE TABLE inbound_receipts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    received_by_user_id BIGINT NOT NULL REFERENCES users(id),
    sender_name VARCHAR(255) NOT NULL,
    sender_phone VARCHAR(50),
    tracking_number VARCHAR(100),
    description VARCHAR(2000) NOT NULL,
    item_condition VARCHAR(20) NOT NULL,
    notes VARCHAR(2000),
    received_at TIMESTAMP NOT NULL,
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_inbound_receipts_company_received
    ON inbound_receipts(company_id, received_at DESC);
