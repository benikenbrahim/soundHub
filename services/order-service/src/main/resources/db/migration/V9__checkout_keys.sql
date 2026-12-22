-- Older callers may still create separate reservations without a checkout key.
ALTER TABLE orders ADD COLUMN checkout_key UUID;
CREATE UNIQUE INDEX orders_owner_checkout_idx ON orders (owner_uid, checkout_key);
CREATE INDEX orders_owner_history_idx ON orders (owner_uid, created_at DESC);
