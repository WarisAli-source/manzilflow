CREATE TABLE customer_shipment_invitation_events (
    id BIGSERIAL PRIMARY KEY,
    shipment_id BIGINT NOT NULL REFERENCES shipments(id),
    invitation_id BIGINT REFERENCES customer_shipment_invitations(id),
    actor_user_id BIGINT REFERENCES users(id),
    actor_customer_id BIGINT REFERENCES customers(id),
    event_type VARCHAR(30) NOT NULL,
    detail VARCHAR(500),
    occurred_at TIMESTAMP NOT NULL,
    CONSTRAINT ck_customer_invitation_event_actor
        CHECK ((actor_user_id IS NOT NULL AND actor_customer_id IS NULL)
            OR (actor_user_id IS NULL AND actor_customer_id IS NOT NULL))
);

CREATE INDEX idx_customer_invitation_events_shipment
    ON customer_shipment_invitation_events(shipment_id, occurred_at DESC, id DESC);

INSERT INTO customer_shipment_invitation_events (
    shipment_id, invitation_id, actor_user_id, event_type, detail, occurred_at
)
SELECT shipment_id, id, issued_by_user_id, 'ISSUED',
       'Initial invitation event recorded during audit-log rollout.', created_at
FROM customer_shipment_invitations;
