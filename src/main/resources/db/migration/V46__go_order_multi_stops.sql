CREATE TABLE go_order_stops (
    order_id BIGINT NOT NULL REFERENCES go_orders(id) ON DELETE CASCADE,
    stop_order INTEGER NOT NULL,
    stop_address VARCHAR(300) NOT NULL,
    stop_lat NUMERIC NOT NULL,
    stop_lng NUMERIC NOT NULL,
    PRIMARY KEY (order_id, stop_order)
);