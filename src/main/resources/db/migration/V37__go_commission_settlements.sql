ALTER TABLE go_fare_rules ADD COLUMN commission_pct NUMERIC(5, 2) NOT NULL DEFAULT 10;
ALTER TABLE go_orders ADD COLUMN commission NUMERIC(10, 2);
CREATE TABLE go_driver_settlements (
    id BIGSERIAL PRIMARY KEY, driver_id BIGINT NOT NULL REFERENCES drivers(id),
    amount NUMERIC(10, 2) NOT NULL, reference VARCHAR(100), note VARCHAR(300),
    created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL);
CREATE INDEX idx_go_settlements_driver ON go_driver_settlements(driver_id);
