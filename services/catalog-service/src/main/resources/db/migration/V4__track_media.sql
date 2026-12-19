CREATE TABLE track_media (
    track_id UUID NOT NULL REFERENCES tracks(id),
    kind VARCHAR(8) NOT NULL CHECK (kind IN ('audio', 'cover')),
    object_key VARCHAR(180) NOT NULL UNIQUE,
    content_type VARCHAR(32) NOT NULL,
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    PRIMARY KEY (track_id, kind)
);
