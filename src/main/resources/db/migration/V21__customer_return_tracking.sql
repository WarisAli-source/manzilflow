ALTER TABLE customer_returns
    ALTER COLUMN status TYPE VARCHAR(30),
    ADD COLUMN assigned_driver_id BIGINT REFERENCES drivers(id),
    ADD COLUMN assigned_vehicle_id BIGINT REFERENCES vehicles(id),
    ADD COLUMN return_destination_address VARCHAR(1000);

CREATE TABLE customer_return_status_history (
    id BIGSERIAL PRIMARY KEY,
    customer_return_id BIGINT NOT NULL REFERENCES customer_returns(id),
    old_status VARCHAR(30),
    new_status VARCHAR(30) NOT NULL,
    actor_user_id BIGINT REFERENCES users(id),
    actor_customer_id BIGINT REFERENCES customers(id),
    remarks VARCHAR(1000),
    changed_at TIMESTAMP NOT NULL,
    CONSTRAINT ck_customer_return_history_actor
        CHECK (actor_user_id IS NOT NULL OR actor_customer_id IS NOT NULL)
);

CREATE INDEX idx_customer_return_history_timeline
    ON customer_return_status_history(customer_return_id, changed_at, id);

CREATE TABLE customer_return_locations (
    id BIGSERIAL PRIMARY KEY,
    customer_return_id BIGINT NOT NULL REFERENCES customer_returns(id),
    driver_id BIGINT NOT NULL REFERENCES drivers(id),
    latitude NUMERIC(10, 7) NOT NULL,
    longitude NUMERIC(10, 7) NOT NULL,
    accuracy_meters NUMERIC(8, 2),
    estimated_arrival_at TIMESTAMP,
    recorded_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_customer_return_locations_timeline
    ON customer_return_locations(customer_return_id, recorded_at DESC, id DESC);

INSERT INTO customer_return_status_history (
    customer_return_id, old_status, new_status, actor_user_id, actor_customer_id,
    remarks, changed_at
)
SELECT id, NULL, status, reviewed_by_user_id, customer_id,
       'Initial state recorded during return tracking rollout.', created_at
FROM customer_returns;
