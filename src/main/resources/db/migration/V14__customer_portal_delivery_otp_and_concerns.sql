CREATE TABLE customers (
    id BIGSERIAL PRIMARY KEY,
    phone_number VARCHAR(20) NOT NULL UNIQUE,
    email VARCHAR(320),
    password_hash VARCHAR(100) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    phone_verified BOOLEAN NOT NULL DEFAULT FALSE,
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL
);

CREATE UNIQUE INDEX uk_customers_email
    ON customers(lower(email)) WHERE email IS NOT NULL;

ALTER TABLE shipments
    ADD COLUMN customer_id BIGINT REFERENCES customers(id);

CREATE INDEX idx_shipments_customer_created
    ON shipments(customer_id, created_at DESC);

CREATE TABLE customer_phone_verifications (
    id BIGSERIAL PRIMARY KEY,
    customer_id BIGINT NOT NULL UNIQUE REFERENCES customers(id),
    code_hash VARCHAR(100) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    resend_count INTEGER NOT NULL DEFAULT 0,
    resend_window_started_at TIMESTAMP NOT NULL,
    last_sent_at TIMESTAMP NOT NULL
);

CREATE TABLE customer_password_resets (
    id BIGSERIAL PRIMARY KEY,
    customer_id BIGINT NOT NULL REFERENCES customers(id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP NOT NULL,
    used_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_customer_password_resets_customer
    ON customer_password_resets(customer_id, expires_at);

CREATE TABLE customer_shipment_invitations (
    id BIGSERIAL PRIMARY KEY,
    shipment_id BIGINT NOT NULL REFERENCES shipments(id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    issued_by_user_id BIGINT NOT NULL REFERENCES users(id),
    expires_at TIMESTAMP NOT NULL,
    used_at TIMESTAMP,
    revoked_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_customer_invitations_shipment
    ON customer_shipment_invitations(shipment_id, expires_at);

CREATE TABLE shipment_delivery_otps (
    id BIGSERIAL PRIMARY KEY,
    shipment_id BIGINT NOT NULL UNIQUE REFERENCES shipments(id),
    code_ciphertext TEXT NOT NULL,
    code_hash VARCHAR(100) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    resend_count INTEGER NOT NULL DEFAULT 0,
    resend_window_started_at TIMESTAMP NOT NULL,
    last_sent_at TIMESTAMP NOT NULL,
    verified_at TIMESTAMP,
    verified_by_user_id BIGINT REFERENCES users(id),
    invalidated_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE shipment_delivery_otp_audit (
    id BIGSERIAL PRIMARY KEY,
    shipment_id BIGINT NOT NULL REFERENCES shipments(id),
    actor_user_id BIGINT REFERENCES users(id),
    event VARCHAR(30) NOT NULL,
    occurred_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_delivery_otp_audit_shipment
    ON shipment_delivery_otp_audit(shipment_id, occurred_at DESC);

CREATE TABLE shipment_delivery_exceptions (
    id BIGSERIAL PRIMARY KEY,
    shipment_id BIGINT NOT NULL REFERENCES shipments(id),
    actor_user_id BIGINT NOT NULL REFERENCES users(id),
    reason VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP NOT NULL
);

CREATE TABLE customer_concerns (
    id BIGSERIAL PRIMARY KEY,
    customer_id BIGINT NOT NULL REFERENCES customers(id),
    shipment_id BIGINT NOT NULL REFERENCES shipments(id),
    category VARCHAR(30) NOT NULL,
    description VARCHAR(4000) NOT NULL,
    status VARCHAR(20) NOT NULL,
    company_response VARCHAR(4000),
    assigned_to_user_id BIGINT REFERENCES users(id),
    updated_by_user_id BIGINT REFERENCES users(id),
    responded_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_customer_concerns_customer_created
    ON customer_concerns(customer_id, created_at DESC);

CREATE INDEX idx_customer_concerns_shipment_status
    ON customer_concerns(shipment_id, status, created_at DESC);
