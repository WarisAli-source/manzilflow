CREATE TABLE drivers (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    driver_code VARCHAR(100) NOT NULL,
    first_name VARCHAR(255) NOT NULL,
    last_name VARCHAR(255) NOT NULL,
    phone_number VARCHAR(50) NOT NULL,
    license_number VARCHAR(100) NOT NULL,
    license_expiry_date DATE NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_drivers_company FOREIGN KEY (company_id) REFERENCES companies(id),
    CONSTRAINT uk_drivers_company_code UNIQUE (company_id, driver_code)
);
