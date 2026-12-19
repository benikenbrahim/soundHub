ALTER TABLE license_issuances ADD COLUMN owner_uid VARCHAR(128);
CREATE INDEX license_owner_track_idx ON license_issuances (owner_uid, track_id);
