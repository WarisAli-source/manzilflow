CREATE TABLE customer_concern_history (
    id BIGSERIAL PRIMARY KEY,
    concern_id BIGINT NOT NULL REFERENCES customer_concerns(id) ON DELETE CASCADE,
    event_type VARCHAR(30) NOT NULL,
    actor_type VARCHAR(20) NOT NULL,
    actor_user_id BIGINT REFERENCES users(id),
    actor_customer_id BIGINT REFERENCES customers(id),
    old_status VARCHAR(20),
    new_status VARCHAR(20),
    message VARCHAR(4000),
    assigned_to_user_id BIGINT REFERENCES users(id),
    occurred_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_customer_concern_history_timeline
    ON customer_concern_history(concern_id, occurred_at, id);

INSERT INTO customer_concern_history
    (concern_id, event_type, actor_type, actor_customer_id, new_status, occurred_at)
SELECT id, 'CREATED', 'CUSTOMER', customer_id, 'OPEN', created_at
FROM customer_concerns;

INSERT INTO customer_concern_history
    (concern_id, event_type, actor_type, actor_user_id, new_status, message, occurred_at)
SELECT id, 'STATUS_SNAPSHOT', 'COMPANY', updated_by_user_id, status,
       'Status recorded at timeline rollout; earlier transition time is unavailable.',
       updated_at
FROM customer_concerns
WHERE status <> 'OPEN';

INSERT INTO customer_concern_history
    (concern_id, event_type, actor_type, actor_user_id, message, occurred_at)
SELECT id, 'RESPONSE_SNAPSHOT', 'COMPANY', updated_by_user_id, company_response,
       COALESCE(responded_at, updated_at)
FROM customer_concerns
WHERE company_response IS NOT NULL;
