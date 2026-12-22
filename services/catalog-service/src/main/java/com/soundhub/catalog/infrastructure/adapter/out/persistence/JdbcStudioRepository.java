package com.soundhub.catalog.infrastructure.adapter.out.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.soundhub.catalog.application.port.out.StudioRepository;
import com.soundhub.catalog.domain.exception.TrackStateException;
import com.soundhub.catalog.domain.model.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class JdbcStudioRepository implements StudioRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public JdbcStudioRepository(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public List<Release> ownedBy(String uid) {
        return jdbc.query("""
                SELECT t.*,
                  EXISTS(SELECT 1 FROM track_media WHERE track_id=t.id AND kind='audio') AS audio,
                  EXISTS(SELECT 1 FROM track_media WHERE track_id=t.id AND kind='cover') AS cover
                FROM tracks t WHERE owner_uid = ? ORDER BY created_at DESC, id
                """, (rs, row) -> {
            var metadata = new TrackMetadata(rs.getString("title"), rs.getString("artist"), rs.getString("genre"),
                    rs.getString("description"), TrackClassification.valueOf(rs.getString("classification")));
            var track = new Track(rs.getObject("id", UUID.class), metadata, TrackStatus.valueOf(rs.getString("status")),
                    rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
            return new Release(track, rs.getBoolean("audio"), rs.getBoolean("cover"), readPricing(rs.getString("pricing_draft")));
        }, uid);
    }

    private PricingDraft readPricing(String value) {
        try {
            return value == null ? null : json.readValue(value, PricingDraft.class);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Invalid saved pricing", error);
        }
    }

    @Override
    public void savePricing(UUID trackId, String uid, PricingDraft pricing) {
        try {
            int updated = jdbc.update("""
                    UPDATE tracks SET pricing_draft=? WHERE id=? AND owner_uid=? AND status <> 'ARCHIVED'
                    """, json.writeValueAsString(pricing), trackId, uid);
            if (updated != 1) throw new TrackStateException("Cannot change pricing for this track.");
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Cannot save pricing", error);
        }
    }
}
