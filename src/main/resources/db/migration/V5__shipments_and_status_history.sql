CREATE SEQUENCE shipment_number_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE shipments (
    id BIGSERIAL PRIMARY KEY,
    shipment_number VARCHAR(30) NOT NULL UNIQUE,
    company_id BIGINT NOT NULL,
    customer_name VARCHAR(255) NOT NULL,
    customer_phone VARCHAR(50) NOT NULL,
    pickup_address VARCHAR(1000) NOT NULL,
    delivery_address VARCHAR(1000) NOT NULL,
    weight NUMERIC(12, 3) NOT NULL CHECK (weight > 0),
    description VARCHAR(2000),
    status VARCHAR(30) NOT NULL,
    assigned_driver_id BIGINT,
    assigned_vehicle_id BIGINT,
    created_by_user_id BIGINT NOT NULL,
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_shipments_company FOREIGN KEY (company_id) REFERENCES companies(id),
    CONSTRAINT fk_shipments_driver FOREIGN KEY (assigned_driver_id) REFERENCES drivers(id),
    CONSTRAINT fk_shipments_vehicle FOREIGN KEY (assigned_vehicle_id) REFERENCES vehicles(id),
    CONSTRAINT fk_shipments_created_by FOREIGN KEY (created_by_user_id) REFERENCES users(id)
);

CREATE INDEX idx_shipments_company_created_at ON shipments(company_id, created_at);
CREATE INDEX idx_shipments_assigned_driver ON shipments(assigned_driver_id);

CREATE TABLE shipment_status_history (
    id BIGSERIAL PRIMARY KEY,
    shipment_id BIGINT NOT NULL,
    old_status VARCHAR(30),
    new_status VARCHAR(30) NOT NULL,
    remarks VARCHAR(2000),
    changed_by VARCHAR(255) NOT NULL,
    changed_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_status_history_shipment FOREIGN KEY (shipment_id) REFERENCES shipments(id)
);

CREATE INDEX idx_shipment_history_shipment_changed
    ON shipment_status_history(shipment_id, changed_at, id);
