CREATE TABLE vehicles (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    vehicle_number VARCHAR(50) NOT NULL,
    vehicle_type VARCHAR(100) NOT NULL,
    capacity NUMERIC(12, 3) NOT NULL CHECK (capacity > 0),
    registration_number VARCHAR(50) NOT NULL,
    insurance_expiry_date DATE NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_vehicles_company FOREIGN KEY (company_id) REFERENCES companies(id),
    CONSTRAINT uk_vehicles_company_number UNIQUE (company_id, vehicle_number),
    CONSTRAINT uk_vehicles_company_registration UNIQUE (company_id, registration_number)
);
