CREATE TABLE go_chat_messages (
    id BIGSERIAL PRIMARY KEY,
    order_id BIGINT NOT NULL REFERENCES go_orders(id) ON DELETE CASCADE,
    sender_type VARCHAR(12) NOT NULL CHECK (sender_type IN ('CUSTOMER', 'DRIVER')),
    sender_id BIGINT NOT NULL,
    sender_name VARCHAR(120) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_go_chat_order_created ON go_chat_messages(order_id, created_at);