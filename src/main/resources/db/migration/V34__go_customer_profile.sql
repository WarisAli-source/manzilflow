CREATE TABLE go_customer_profiles (
    id BIGSERIAL PRIMARY KEY, customer_id BIGINT NOT NULL UNIQUE REFERENCES customers(id),
    full_name VARCHAR(100) NOT NULL, photo_url VARCHAR(500),
    emergency_name VARCHAR(100), emergency_phone VARCHAR(20),
    created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL);
CREATE TABLE go_saved_places (
    id BIGSERIAL PRIMARY KEY, customer_id BIGINT NOT NULL REFERENCES customers(id),
    label VARCHAR(30) NOT NULL, address VARCHAR(300) NOT NULL, lat NUMERIC(9, 6) NOT NULL, lng NUMERIC(9, 6) NOT NULL,
    created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uq_go_saved_place UNIQUE (customer_id, label));
