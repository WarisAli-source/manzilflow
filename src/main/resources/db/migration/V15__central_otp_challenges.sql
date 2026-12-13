CREATE TABLE otp_challenges (
    id BIGSERIAL PRIMARY KEY,
    purpose VARCHAR(40) NOT NULL,
    customer_id BIGINT REFERENCES customers(id),
    shipment_id BIGINT REFERENCES shipments(id),
    recipient_phone VARCHAR(50) NOT NULL,
    code_hash VARCHAR(100) NOT NULL,
    hash_algorithm VARCHAR(12) NOT NULL DEFAULT 'BCRYPT',
    code_ciphertext TEXT,
    expires_at TIMESTAMP NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 5,
    resend_count INTEGER NOT NULL DEFAULT 0,
    issued_at TIMESTAMP NOT NULL,
    last_sent_at TIMESTAMP NOT NULL,
    consumed_at TIMESTAMP,
    invalidated_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_otp_challenges_customer_purpose
    ON otp_challenges(customer_id, purpose, created_at DESC);

CREATE INDEX idx_otp_challenges_shipment_purpose
    ON otp_challenges(shipment_id, purpose, created_at DESC);

CREATE INDEX idx_otp_challenges_phone_created
    ON otp_challenges(recipient_phone, created_at DESC);

INSERT INTO otp_challenges (
    purpose, customer_id, recipient_phone, code_hash, expires_at, attempts,
    max_attempts, resend_count, issued_at, last_sent_at, created_at
)
SELECT 'CUSTOMER_PHONE_VERIFICATION', c.id, c.phone_number, v.code_hash,
       v.expires_at, v.attempts, 5, v.resend_count, v.last_sent_at,
       v.last_sent_at, v.last_sent_at
FROM customer_phone_verifications v
JOIN customers c ON c.id = v.customer_id;

INSERT INTO otp_challenges (
    purpose, customer_id, recipient_phone, code_hash, hash_algorithm,
    expires_at, attempts, max_attempts, issued_at, last_sent_at,
    consumed_at, created_at
)
SELECT 'CUSTOMER_PASSWORD_RESET', c.id, c.phone_number, r.token_hash, 'SHA256',
       r.expires_at, 0, 5, r.created_at, r.created_at, r.used_at, r.created_at
FROM customer_password_resets r
JOIN customers c ON c.id = r.customer_id;

INSERT INTO otp_challenges (
    purpose, customer_id, shipment_id, recipient_phone, code_hash,
    code_ciphertext, expires_at, attempts, max_attempts, resend_count,
    issued_at, last_sent_at, consumed_at, invalidated_at, created_at
)
SELECT 'SHIPMENT_DELIVERY', s.customer_id, s.id, s.customer_phone,
       o.code_hash, o.code_ciphertext, o.expires_at, o.attempts, 5,
       o.resend_count, o.created_at, o.last_sent_at, o.verified_at,
       o.invalidated_at, o.created_at
FROM shipment_delivery_otps o
JOIN shipments s ON s.id = o.shipment_id;
