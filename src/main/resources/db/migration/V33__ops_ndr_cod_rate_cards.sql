CREATE TABLE delivery_attempts (
    id BIGSERIAL PRIMARY KEY, shipment_id BIGINT NOT NULL REFERENCES shipments(id),
    driver_id BIGINT REFERENCES drivers(id), reason VARCHAR(30) NOT NULL, note VARCHAR(500),
    attempted_at TIMESTAMP NOT NULL, reattempt_on DATE, resolved BOOLEAN NOT NULL DEFAULT FALSE,
    resolution_note VARCHAR(500),
    created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL);
CREATE INDEX idx_delivery_attempts_shipment ON delivery_attempts(shipment_id);
CREATE TABLE cod_entries (
    id BIGSERIAL PRIMARY KEY, shipment_id BIGINT NOT NULL UNIQUE REFERENCES shipments(id),
    company_id BIGINT NOT NULL REFERENCES companies(id), driver_id BIGINT REFERENCES drivers(id),
    amount NUMERIC(12, 2) NOT NULL, collected_at TIMESTAMP, handed_over_at TIMESTAMP,
    remitted_at TIMESTAMP, remittance_ref VARCHAR(100),
    created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL);
CREATE INDEX idx_cod_entries_company ON cod_entries(company_id);
CREATE TABLE rate_cards (
    id BIGSERIAL PRIMARY KEY, company_id BIGINT NOT NULL REFERENCES companies(id),
    name VARCHAR(100) NOT NULL, max_weight_kg NUMERIC(8, 2), base_charge NUMERIC(10, 2) NOT NULL,
    per_kg NUMERIC(10, 2) NOT NULL, per_km NUMERIC(10, 2) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL);
CREATE INDEX idx_rate_cards_company ON rate_cards(company_id);
