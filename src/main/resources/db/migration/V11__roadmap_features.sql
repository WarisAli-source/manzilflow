ALTER TABLE shipments
    ADD COLUMN customer_email VARCHAR(320);

ALTER TABLE shipment_status_history
    ADD COLUMN actor_user_id BIGINT REFERENCES users(id);

CREATE TABLE shipment_assignment_history (
    id BIGSERIAL PRIMARY KEY,
    shipment_id BIGINT NOT NULL REFERENCES shipments(id),
    previous_driver_id BIGINT REFERENCES drivers(id),
    new_driver_id BIGINT REFERENCES drivers(id),
    previous_vehicle_id BIGINT REFERENCES vehicles(id),
    new_vehicle_id BIGINT REFERENCES vehicles(id),
    actor_user_id BIGINT NOT NULL REFERENCES users(id),
    changed_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_shipment_assignment_history_shipment_changed
    ON shipment_assignment_history(shipment_id, changed_at DESC);

CREATE TABLE driver_locations (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    driver_id BIGINT NOT NULL REFERENCES drivers(id),
    shipment_id BIGINT NOT NULL REFERENCES shipments(id),
    latitude NUMERIC(10, 7) NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude NUMERIC(10, 7) NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    accuracy_meters NUMERIC(8, 2),
    estimated_arrival_at TIMESTAMP,
    recorded_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_driver_locations_shipment_recorded
    ON driver_locations(shipment_id, recorded_at DESC, id DESC);

ALTER TABLE invoices
    ADD COLUMN due_date DATE,
    ADD COLUMN payment_terms_days INTEGER,
    ADD COLUMN currency_code VARCHAR(3),
    ADD COLUMN tax_rate NUMERIC(5, 2);

UPDATE invoices
SET due_date = invoice_date + 30,
    payment_terms_days = 30,
    currency_code = 'USD',
    tax_rate = 0;

ALTER TABLE invoices
    ALTER COLUMN due_date SET NOT NULL,
    ALTER COLUMN payment_terms_days SET NOT NULL,
    ALTER COLUMN currency_code SET NOT NULL,
    ALTER COLUMN tax_rate SET NOT NULL;

CREATE INDEX idx_invoices_due_status ON invoices(due_date, payment_status);

CREATE TABLE invoice_payments (
    id BIGSERIAL PRIMARY KEY,
    invoice_id BIGINT NOT NULL REFERENCES invoices(id),
    receipt_number VARCHAR(40) NOT NULL UNIQUE,
    amount NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    payment_date DATE NOT NULL,
    payment_method VARCHAR(50) NOT NULL,
    reference VARCHAR(255),
    actor_user_id BIGINT NOT NULL REFERENCES users(id),
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_invoice_payments_invoice_date
    ON invoice_payments(invoice_id, payment_date, id);

CREATE TABLE invoice_audit_history (
    id BIGSERIAL PRIMARY KEY,
    invoice_id BIGINT NOT NULL REFERENCES invoices(id),
    actor_user_id BIGINT NOT NULL REFERENCES users(id),
    action VARCHAR(40) NOT NULL,
    old_status VARCHAR(30),
    new_status VARCHAR(30),
    details VARCHAR(1000),
    changed_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_invoice_audit_history_invoice_changed
    ON invoice_audit_history(invoice_id, changed_at DESC);

ALTER TABLE documents
    ADD CONSTRAINT uk_documents_id_shipment UNIQUE (id, shipment_id);

CREATE TABLE proof_of_delivery (
    id BIGSERIAL PRIMARY KEY,
    shipment_id BIGINT NOT NULL UNIQUE REFERENCES shipments(id),
    delivery_document_id BIGINT NOT NULL,
    signature_document_id BIGINT,
    recipient_name VARCHAR(255) NOT NULL,
    delivered_at TIMESTAMP NOT NULL,
    latitude NUMERIC(10, 7),
    longitude NUMERIC(10, 7),
    captured_by_user_id BIGINT NOT NULL REFERENCES users(id),
    CONSTRAINT fk_pod_delivery_document
        FOREIGN KEY (delivery_document_id, shipment_id)
        REFERENCES documents(id, shipment_id),
    CONSTRAINT fk_pod_signature_document
        FOREIGN KEY (signature_document_id, shipment_id)
        REFERENCES documents(id, shipment_id),
    CONSTRAINT chk_pod_latitude CHECK (latitude IS NULL OR latitude BETWEEN -90 AND 90),
    CONSTRAINT chk_pod_longitude CHECK (longitude IS NULL OR longitude BETWEEN -180 AND 180)
);

CREATE TABLE notification_deliveries (
    id BIGSERIAL PRIMARY KEY,
    event_key VARCHAR(180) NOT NULL,
    channel VARCHAR(10) NOT NULL,
    recipient VARCHAR(320) NOT NULL,
    status VARCHAR(20) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error VARCHAR(1000),
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_notification_event_channel UNIQUE (event_key, channel)
);
