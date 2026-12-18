ALTER TABLE go_orders ADD COLUMN scheduled_for TIMESTAMP WITH TIME ZONE;
CREATE INDEX IF NOT EXISTS idx_go_orders_scheduled ON go_orders(scheduled_for) WHERE scheduled_for IS NOT NULL;
