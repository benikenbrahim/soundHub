package com.soundhub.catalog.infrastructure.adapter.out.persistence;

import com.soundhub.catalog.domain.model.TrackClassification;
import com.soundhub.catalog.domain.model.TrackStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface SpringDataTrackRepository extends JpaRepository<TrackJpaEntity, UUID> {

    @Query("""
            select t from TrackJpaEntity t
            where t.status = :status
              and (:query = '' or locate(lower(:query), lower(t.title)) > 0
                               or locate(lower(:query), lower(t.artist)) > 0)
              and (:artist = '' or lower(t.artist) = lower(:artist))
              and (:genre = '' or lower(t.genre) = lower(:genre))
              and (:classification is null or t.classification = :classification)
            order by t.createdAt desc, t.id desc
            """)
    List<TrackJpaEntity> search(TrackStatus status, String query, String artist, String genre,
                                TrackClassification classification, Pageable pageable);
}
