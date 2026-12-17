CREATE INDEX IF NOT EXISTS idx_go_orders_status_id ON go_orders(status, id);
CREATE INDEX IF NOT EXISTS idx_go_orders_customer_id_desc ON go_orders(customer_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_go_orders_driver_id_desc ON go_orders(driver_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_drivers_go_online ON drivers(go_online) WHERE go_online;
