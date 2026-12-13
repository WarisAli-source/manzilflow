ALTER TABLE invoice_audit_history
    ALTER COLUMN actor_user_id DROP NOT NULL;

ALTER TABLE notification_deliveries
    ADD COLUMN subject VARCHAR(255) NOT NULL DEFAULT '',
    ADD COLUMN message TEXT NOT NULL DEFAULT '';
