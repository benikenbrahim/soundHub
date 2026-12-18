-- Older accepted orders never initiated a payment and keep these columns null.
ALTER TABLE orders ADD COLUMN payment_request_id UUID UNIQUE;
ALTER TABLE orders ADD COLUMN payment_id UUID UNIQUE;
ALTER TABLE orders ADD COLUMN payment_event_id UUID UNIQUE;

CREATE TABLE payment_outbox (
    message_id UUID PRIMARY KEY,
    correlation_id UUID NOT NULL,
    payload TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at TIMESTAMP WITH TIME ZONE,
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX payment_outbox_pending_idx ON payment_outbox (published_at, next_attempt_at);
