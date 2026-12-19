ALTER TABLE orders ADD COLUMN license_id UUID UNIQUE;

CREATE TABLE order_saga_events (
    order_id UUID NOT NULL REFERENCES orders(id),
    sequence_no INTEGER NOT NULL,
    event_id UUID NOT NULL UNIQUE,
    event_type VARCHAR(32) NOT NULL,
    track_id UUID NOT NULL,
    request_id UUID,
    payment_id UUID,
    license_id UUID,
    failure_reason TEXT,
    next_request_id UUID UNIQUE,
    recorded_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (order_id, sequence_no)
);

-- Resume existing payment requests. Do not publish commands for historical orders.
INSERT INTO order_saga_events (order_id, sequence_no, event_id, event_type, track_id, next_request_id, recorded_at)
SELECT id, 1, id, 'ORDER_RESERVED', track_id, payment_request_id, created_at
FROM orders WHERE payment_request_id IS NOT NULL;

INSERT INTO order_saga_events (order_id, sequence_no, event_id, event_type, track_id, request_id, payment_id)
SELECT id, 2, payment_event_id,
       CASE WHEN status = 'PAID' THEN 'PAYMENT_SUCCEEDED' ELSE 'PAYMENT_FAILED' END,
       track_id, payment_request_id, payment_id
FROM orders WHERE payment_event_id IS NOT NULL AND status IN ('PAID', 'PAYMENT_FAILED');

-- These commands are prepared only. The outbox relay cannot dispatch them.
CREATE TABLE prepared_compensations (
    command_id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    sequence_no INTEGER NOT NULL,
    command_type VARCHAR(40) NOT NULL,
    version INTEGER NOT NULL DEFAULT 1,
    cause_event_id UUID NOT NULL REFERENCES order_saga_events(event_id),
    payment_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (order_id, sequence_no),
    UNIQUE (order_id, command_type)
);
