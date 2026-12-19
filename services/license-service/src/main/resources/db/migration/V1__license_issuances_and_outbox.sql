CREATE TABLE license_issuances (
    order_id UUID PRIMARY KEY,
    track_id UUID NOT NULL,
    payment_id UUID NOT NULL UNIQUE,
    request_id UUID NOT NULL UNIQUE,
    license_id UUID UNIQUE,
    failure_reason TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK ((license_id IS NULL) <> (failure_reason IS NULL))
);

-- Use the existing shared relay's table name.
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
