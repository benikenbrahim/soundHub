-- Reuse the validated RabbitMQ envelope. Only the delivery state and trusted UID are new.
CREATE TABLE notification_outbox (
    message_id UUID PRIMARY KEY REFERENCES message_inbox(message_id),
    owner_uid VARCHAR(128) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    delivered_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX notification_due_idx ON notification_outbox (next_attempt_at);
