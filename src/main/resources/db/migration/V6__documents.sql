CREATE TABLE documents (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    shipment_id BIGINT NOT NULL,
    document_type VARCHAR(30) NOT NULL,
    original_file_name VARCHAR(255) NOT NULL,
    storage_file_name VARCHAR(100) NOT NULL UNIQUE,
    content_type VARCHAR(100) NOT NULL,
    file_size BIGINT NOT NULL CHECK (file_size > 0),
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_documents_company FOREIGN KEY (company_id) REFERENCES companies(id),
    CONSTRAINT fk_documents_shipment FOREIGN KEY (shipment_id) REFERENCES shipments(id)
);

CREATE INDEX idx_documents_shipment_created_at ON documents(shipment_id, created_at);
CREATE INDEX idx_documents_company ON documents(company_id);
