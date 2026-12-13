ALTER TABLE otp_challenges
    ADD COLUMN recipient VARCHAR(320);

UPDATE otp_challenges SET recipient = recipient_phone;

ALTER TABLE otp_challenges
    ALTER COLUMN recipient SET NOT NULL,
    ALTER COLUMN recipient_phone DROP NOT NULL,
    ADD COLUMN user_id BIGINT REFERENCES users(id);

CREATE INDEX idx_otp_challenges_user_purpose
    ON otp_challenges(user_id, purpose, created_at DESC);

CREATE INDEX idx_otp_challenges_recipient_created
    ON otp_challenges(recipient, created_at DESC);

CREATE TABLE login_rate_limits (
    principal_hash VARCHAR(64) PRIMARY KEY,
    failure_count INTEGER NOT NULL,
    window_started_at TIMESTAMP NOT NULL,
    locked_until TIMESTAMP,
    updated_at TIMESTAMP NOT NULL
);
