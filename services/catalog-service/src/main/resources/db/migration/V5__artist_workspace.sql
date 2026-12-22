-- Planning data only. This never sets checkout terms or issues rights.
ALTER TABLE tracks ADD COLUMN pricing_draft TEXT;
CREATE INDEX tracks_artist_created_idx ON tracks(owner_uid, created_at DESC);
