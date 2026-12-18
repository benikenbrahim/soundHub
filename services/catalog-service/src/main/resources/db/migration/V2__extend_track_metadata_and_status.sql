-- Existing title-only drafts keep their identity and default to FREE.
ALTER TABLE tracks ADD COLUMN artist VARCHAR(200);
ALTER TABLE tracks ADD COLUMN genre VARCHAR(100);
ALTER TABLE tracks ADD COLUMN description VARCHAR(2000);
ALTER TABLE tracks ADD COLUMN classification VARCHAR(16) DEFAULT 'FREE' NOT NULL;
ALTER TABLE tracks ADD COLUMN version BIGINT DEFAULT 0 NOT NULL;

ALTER TABLE tracks ADD CONSTRAINT tracks_classification_check
    CHECK (classification IN ('FREE', 'PREMIUM'));
ALTER TABLE tracks ADD CONSTRAINT tracks_status_check
    CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED'));
ALTER TABLE tracks ADD CONSTRAINT tracks_published_metadata_check
    CHECK (status <> 'PUBLISHED' OR (artist IS NOT NULL AND genre IS NOT NULL));

CREATE INDEX tracks_status_created_at_idx ON tracks (status, created_at DESC, id DESC);
