ALTER TABLE companies ADD COLUMN plan_name VARCHAR(30) NOT NULL DEFAULT 'STANDARD';
ALTER TABLE companies ADD COLUMN max_drivers INTEGER;
ALTER TABLE companies ADD COLUMN max_shipments_per_month INTEGER;
ALTER TABLE companies ADD COLUMN monthly_price NUMERIC(12, 2);
ALTER TABLE companies ADD COLUMN brand_color VARCHAR(7);
ALTER TABLE companies ADD COLUMN logo_storage_name VARCHAR(255);
ALTER TABLE companies ADD COLUMN driver_trip_rate NUMERIC(12, 2);

CREATE TABLE saved_contacts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    name VARCHAR(255) NOT NULL,
    phone VARCHAR(50) NOT NULL,
    email VARCHAR(320),
    pickup_address VARCHAR(1000),
    delivery_address VARCHAR(1000),
    credit_limit NUMERIC(12, 2),
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL
);
CREATE TABLE vehicle_expenses (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    vehicle_id BIGINT NOT NULL REFERENCES vehicles(id),
    expense_type VARCHAR(20) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    expense_date DATE NOT NULL,
    notes VARCHAR(500),
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL
);
CREATE TABLE driver_shifts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    driver_id BIGINT NOT NULL REFERENCES drivers(id),
    started_at TIMESTAMP NOT NULL,
    ended_at TIMESTAMP,
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL
);
CREATE TABLE claims (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    shipment_id BIGINT NOT NULL REFERENCES shipments(id),
    claim_type VARCHAR(20) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    claimed_amount NUMERIC(12, 2) NOT NULL,
    status VARCHAR(20) NOT NULL,
    approved_amount NUMERIC(12, 2),
    resolution_note VARCHAR(1000),
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL
);
CREATE TABLE shipment_ratings (
    id BIGSERIAL PRIMARY KEY,
    shipment_id BIGINT NOT NULL UNIQUE REFERENCES shipments(id),
    company_id BIGINT NOT NULL REFERENCES companies(id),
    driver_id BIGINT REFERENCES drivers(id),
    driver_stars INTEGER NOT NULL,
    delivery_stars INTEGER NOT NULL,
    comment VARCHAR(1000),
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL
);
