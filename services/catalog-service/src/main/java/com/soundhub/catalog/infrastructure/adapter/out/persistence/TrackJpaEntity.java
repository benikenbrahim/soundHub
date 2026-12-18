package com.soundhub.catalog.infrastructure.adapter.out.persistence;

import com.soundhub.catalog.domain.model.TrackStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tracks")
public class TrackJpaEntity {

    @Id
    private UUID id;

    @Column(nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TrackStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected TrackJpaEntity() {
    }

    TrackJpaEntity(UUID id, String title, TrackStatus status, Instant createdAt) {
        this.id = id;
        this.title = title;
        this.status = status;
        this.createdAt = createdAt;
    }
}
