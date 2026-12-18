package com.soundhub.catalog.application.service;

import com.soundhub.catalog.application.port.out.TrackRepository;
import com.soundhub.catalog.domain.exception.InvalidTrackTitleException;
import com.soundhub.catalog.domain.exception.TrackStateException;
import com.soundhub.catalog.domain.model.Track;
import com.soundhub.catalog.domain.model.TrackClassification;
import com.soundhub.catalog.domain.model.TrackMetadata;
import com.soundhub.catalog.domain.model.TrackStatus;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TrackServiceTest {

    private final TrackRepository repository = mock(TrackRepository.class);
    private final TrackService service = new TrackService(repository);
    private final TrackMetadata metadata = new TrackMetadata("Song", "Mia", "Jazz", null, TrackClassification.FREE);

    @Test
    void savesAndReturnsTheNewDraft() {
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        Track track = service.createTrack(metadata);

        verify(repository).save(track);
        assertEquals(TrackStatus.DRAFT, track.status());
        assertEquals(metadata, track.metadata());
    }

    @Test
    void doesNotSaveAnInvalidTrack() {
        assertThrows(InvalidTrackTitleException.class, () ->
                service.createTrack(new TrackMetadata("  ", null, null, null, null)));

        verifyNoInteractions(repository);
    }

    @Test
    void doesNotUpdateMissingTracks() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThrows(TrackNotFoundException.class, () -> service.updateTrack(id, metadata));

        verify(repository, never()).save(any());
    }

    @Test
    void doesNotSaveRejectedTransitions() {
        Track archived = Track.createDraft(metadata).archive();
        when(repository.findById(archived.id())).thenReturn(Optional.of(archived));

        assertThrows(TrackStateException.class, () -> service.publishTrack(archived.id()));

        verify(repository, never()).save(any());
    }
}
