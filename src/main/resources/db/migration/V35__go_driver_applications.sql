ALTER TABLE drivers ADD COLUMN independent BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE drivers ADD COLUMN go_vehicle_type VARCHAR(20);
ALTER TABLE drivers ADD COLUMN vehicle_number VARCHAR(20);
CREATE TABLE go_driver_applications (
    id BIGSERIAL PRIMARY KEY, email VARCHAR(320) NOT NULL UNIQUE, phone_number VARCHAR(20) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL, token_hash VARCHAR(64) NOT NULL,
    full_name VARCHAR(100) NOT NULL, city VARCHAR(80), date_of_birth DATE,
    vehicle_type VARCHAR(20), vehicle_number VARCHAR(20), vehicle_model VARCHAR(80),
    license_number VARCHAR(50), license_expiry DATE, id_proof_type VARCHAR(20), id_proof_number VARCHAR(40),
    payout_upi VARCHAR(80), payout_account_name VARCHAR(100), payout_account_number VARCHAR(30), payout_ifsc VARCHAR(15),
    status VARCHAR(20) NOT NULL, review_note VARCHAR(300), reviewed_by VARCHAR(255), reviewed_at TIMESTAMP, submitted_at TIMESTAMP,
    driver_id BIGINT REFERENCES drivers(id),
    created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL);
CREATE INDEX idx_go_driver_applications_status ON go_driver_applications(status);
CREATE TABLE go_driver_documents (
    id BIGSERIAL PRIMARY KEY, application_id BIGINT NOT NULL REFERENCES go_driver_applications(id),
    doc_type VARCHAR(20) NOT NULL, storage_name VARCHAR(255) NOT NULL, original_name VARCHAR(255), content_type VARCHAR(100),
    created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uq_go_driver_doc UNIQUE (application_id, doc_type));
