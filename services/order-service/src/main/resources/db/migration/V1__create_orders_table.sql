CREATE TABLE orders (
    id UUID PRIMARY KEY,
    track_id UUID NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
