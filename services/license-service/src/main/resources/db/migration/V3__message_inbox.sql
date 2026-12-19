CREATE TABLE message_inbox (
    message_id UUID PRIMARY KEY,
    payload TEXT NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX payment_outbox_correlation_idx ON payment_outbox (correlation_id);
