package com.soundhub.catalog.infrastructure.adapter.out.persistence;

import com.soundhub.catalog.application.port.out.MediaRepository;
import com.soundhub.catalog.domain.exception.TrackStateException;
import com.soundhub.catalog.domain.model.MediaFile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcMediaRepository implements MediaRepository {
    private final JdbcTemplate jdbc;

    public JdbcMediaRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<MediaFile> find(UUID id, MediaFile.Kind kind) {
        return jdbc.query("SELECT * FROM track_media WHERE track_id = ? AND kind = ?",
                (rs, row) -> new MediaFile(rs.getString("object_key"), rs.getString("content_type"),
                        rs.getLong("size_bytes")), id, kind.name()).stream().findFirst();
    }

    @Override
    @Transactional
    public Optional<MediaFile> replaceDraft(UUID id, long version, MediaFile.Kind kind, MediaFile file) {
        // The track may have been published while Firebase was receiving the file.
        var locked = jdbc.queryForList(
                "SELECT id FROM tracks WHERE id = ? AND version = ? AND status = 'DRAFT' FOR UPDATE",
                UUID.class, id, version);
        if (locked.isEmpty()) {
            throw new TrackStateException("The draft changed during upload.");
        }
        var previous = find(id, kind);
        jdbc.update("DELETE FROM track_media WHERE track_id = ? AND kind = ?", id, kind.name());
        jdbc.update("""
                INSERT INTO track_media (track_id, kind, object_key, content_type, size_bytes)
                VALUES (?, ?, ?, ?, ?)
                """, id, kind.name(), file.key(), file.contentType(), file.size());
        return previous;
    }
}
