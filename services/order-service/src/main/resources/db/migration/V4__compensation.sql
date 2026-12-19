ALTER TABLE orders ADD COLUMN released_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE prepared_compensations ADD COLUMN dispatched_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE prepared_compensations ADD COLUMN confirmed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE orders ADD COLUMN expires_at TIMESTAMP WITH TIME ZONE;
CREATE INDEX orders_expiry_idx ON orders (status, expires_at);
UPDATE orders SET expires_at = created_at + INTERVAL '15' MINUTE
WHERE id IN (SELECT order_id FROM order_saga_events WHERE next_request_id IS NOT NULL
             AND event_type = 'PAYMENT_SUCCEEDED') AND status = 'PAID'
   OR status = 'ACCEPTED' AND payment_request_id IS NOT NULL;
