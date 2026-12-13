-- Audit columns (created_by/at, updated_by/at) on every entity table.

ALTER TABLE customer_concern_history
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP;
UPDATE customer_concern_history SET created_at = occurred_at, updated_at = occurred_at;
ALTER TABLE customer_concern_history
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE customer_concerns
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255);

ALTER TABLE customer_password_resets
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN updated_at TIMESTAMP;
UPDATE customer_password_resets SET updated_at = created_at;
ALTER TABLE customer_password_resets
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE customer_phone_verifications
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP;
UPDATE customer_phone_verifications SET created_at = last_sent_at, updated_at = last_sent_at;
ALTER TABLE customer_phone_verifications
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE customer_return_locations
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP;
UPDATE customer_return_locations SET created_at = recorded_at, updated_at = recorded_at;
ALTER TABLE customer_return_locations
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE customer_return_status_history
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP;
UPDATE customer_return_status_history SET created_at = changed_at, updated_at = changed_at;
ALTER TABLE customer_return_status_history
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE customer_shipment_invitation_events
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP;
UPDATE customer_shipment_invitation_events SET created_at = occurred_at, updated_at = occurred_at;
ALTER TABLE customer_shipment_invitation_events
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE customer_shipment_invitations
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN updated_at TIMESTAMP;
UPDATE customer_shipment_invitations SET updated_at = created_at;
ALTER TABLE customer_shipment_invitations
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE driver_locations
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP;
UPDATE driver_locations SET created_at = recorded_at, updated_at = recorded_at;
ALTER TABLE driver_locations
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE in_app_notifications
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN updated_at TIMESTAMP;
UPDATE in_app_notifications SET updated_at = created_at;
ALTER TABLE in_app_notifications
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE invoice_audit_history
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP;
UPDATE invoice_audit_history SET created_at = changed_at, updated_at = changed_at;
ALTER TABLE invoice_audit_history
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE notification_deliveries
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP;
UPDATE notification_deliveries SET created_at = updated_at;
ALTER TABLE notification_deliveries
    ALTER COLUMN created_at SET NOT NULL;

ALTER TABLE otp_challenges
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN updated_at TIMESTAMP;
UPDATE otp_challenges SET updated_at = created_at;
ALTER TABLE otp_challenges
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE proof_of_delivery
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP;
UPDATE proof_of_delivery SET created_at = delivered_at, updated_at = delivered_at;
ALTER TABLE proof_of_delivery
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE revoked_tokens
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP;
UPDATE revoked_tokens SET created_at = (CURRENT_TIMESTAMP AT TIME ZONE 'UTC'), updated_at = (CURRENT_TIMESTAMP AT TIME ZONE 'UTC');
ALTER TABLE revoked_tokens
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE shipment_assignment_history
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP;
UPDATE shipment_assignment_history SET created_at = changed_at, updated_at = changed_at;
ALTER TABLE shipment_assignment_history
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE shipment_delivery_exceptions
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN updated_at TIMESTAMP;
UPDATE shipment_delivery_exceptions SET updated_at = created_at;
ALTER TABLE shipment_delivery_exceptions
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE shipment_delivery_otp_audit
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP;
UPDATE shipment_delivery_otp_audit SET created_at = occurred_at, updated_at = occurred_at;
ALTER TABLE shipment_delivery_otp_audit
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE shipment_delivery_otps
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255);

ALTER TABLE shipment_status_history
    ADD COLUMN created_by VARCHAR(255),
    ADD COLUMN updated_by VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP,
    ADD COLUMN updated_at TIMESTAMP;
UPDATE shipment_status_history SET created_at = changed_at, updated_at = changed_at;
ALTER TABLE shipment_status_history
    ALTER COLUMN created_at SET NOT NULL,
    ALTER COLUMN updated_at SET NOT NULL;
