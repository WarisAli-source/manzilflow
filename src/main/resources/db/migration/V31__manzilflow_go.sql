CREATE TABLE go_fare_rules (
    vehicle_type VARCHAR(20) PRIMARY KEY, base_fare NUMERIC(10, 2) NOT NULL,
    per_km NUMERIC(10, 2) NOT NULL, min_fare NUMERIC(10, 2) NOT NULL);
INSERT INTO go_fare_rules VALUES ('BIKE', 20, 8, 40), ('AUTO', 40, 12, 80), ('MINI_TRUCK', 150, 25, 300);
CREATE TABLE go_orders (
    id BIGSERIAL PRIMARY KEY, customer_id BIGINT NOT NULL REFERENCES customers(id),
    driver_id BIGINT REFERENCES drivers(id), status VARCHAR(20) NOT NULL, vehicle_type VARCHAR(20) NOT NULL,
    pickup_address VARCHAR(300) NOT NULL, pickup_lat NUMERIC(9, 6) NOT NULL, pickup_lng NUMERIC(9, 6) NOT NULL,
    drop_address VARCHAR(300) NOT NULL, drop_lat NUMERIC(9, 6) NOT NULL, drop_lng NUMERIC(9, 6) NOT NULL,
    item_description VARCHAR(300), receiver_name VARCHAR(100) NOT NULL, receiver_phone VARCHAR(20) NOT NULL,
    distance_km NUMERIC(8, 2) NOT NULL, fare NUMERIC(10, 2) NOT NULL, payment_mode VARCHAR(10) NOT NULL,
    delivery_code VARCHAR(6) NOT NULL, code_attempts INTEGER NOT NULL DEFAULT 0,
    driver_lat NUMERIC(9, 6), driver_lng NUMERIC(9, 6), driver_location_at TIMESTAMP,
    assigned_at TIMESTAMP, picked_up_at TIMESTAMP, delivered_at TIMESTAMP, cancelled_at TIMESTAMP,
    cancel_reason VARCHAR(200), rating INTEGER,
    created_by VARCHAR(255), created_at TIMESTAMP NOT NULL, updated_by VARCHAR(255), updated_at TIMESTAMP NOT NULL);
CREATE INDEX idx_go_orders_customer ON go_orders(customer_id);
CREATE INDEX idx_go_orders_driver_status ON go_orders(driver_id, status);
