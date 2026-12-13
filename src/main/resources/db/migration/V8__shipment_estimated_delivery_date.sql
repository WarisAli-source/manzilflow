ALTER TABLE shipments ADD COLUMN estimated_delivery_date DATE;

CREATE INDEX idx_shipments_company_estimated_delivery_date
    ON shipments(company_id, estimated_delivery_date);
