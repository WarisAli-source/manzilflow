CREATE TABLE customer_concern_attachments (
    id BIGSERIAL PRIMARY KEY,
    concern_id BIGINT NOT NULL REFERENCES customer_concerns(id) ON DELETE CASCADE,
    uploaded_by_type VARCHAR(20) NOT NULL,
    original_file_name VARCHAR(255) NOT NULL,
    storage_file_name VARCHAR(100) NOT NULL UNIQUE,
    content_type VARCHAR(100) NOT NULL,
    file_size BIGINT NOT NULL CHECK (file_size > 0),
    created_by VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(255),
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_customer_concern_attachments_concern
    ON customer_concern_attachments(concern_id, created_at, id);
