package com.soundhub.catalog.application.service;

import com.soundhub.catalog.domain.exception.InvalidTrackTitleException;
import com.soundhub.catalog.domain.model.Track;
import com.soundhub.catalog.domain.model.TrackStatus;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CreateTrackServiceTest {

    private final List<Track> savedTracks = new ArrayList<>();
    private final CreateTrackService service = new CreateTrackService(savedTracks::add);

    @Test
    void savesAndReturnsTheNewDraft() {
        Track track = service.createTrack("Night Session");

        assertEquals(List.of(track), savedTracks);
        assertEquals(TrackStatus.DRAFT, track.status());
    }

    @Test
    void doesNotSaveAnInvalidTrack() {
        assertThrows(InvalidTrackTitleException.class, () -> service.createTrack("   "));

        assertTrue(savedTracks.isEmpty());
    }
}
