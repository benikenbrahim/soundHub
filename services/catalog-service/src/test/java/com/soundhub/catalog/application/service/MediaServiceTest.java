package com.soundhub.catalog.application.service;

import com.soundhub.catalog.application.port.in.QueryTracksUseCase;
import com.soundhub.catalog.application.port.out.*;
import com.soundhub.catalog.domain.exception.TrackStateException;
import com.soundhub.catalog.domain.model.*;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.Optional;
import java.util.UUID;

import static com.soundhub.catalog.domain.model.MediaFile.Kind.audio;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class MediaServiceTest {
    private final QueryTracksUseCase tracks = mock(QueryTracksUseCase.class);
    private final MediaStorage storage = mock(MediaStorage.class);
    private final MediaRepository files = mock(MediaRepository.class);
    private final LicenseAccess licenses = mock(LicenseAccess.class);
    private final MediaService service = new MediaService(tracks, files, storage, licenses);
    private final UUID id = UUID.randomUUID();
    private final Track draft = new Track(id, new TrackMetadata("Song", "Artist", "Pop", null,
            TrackClassification.PREMIUM), TrackStatus.DRAFT, java.time.Instant.now(), 0L);

    @Test
    void neverOpensPremiumStorageWhenLicenseServiceIsUnavailable() {
        when(files.find(id, audio)).thenReturn(Optional.of(new MediaFile("private", "audio/mpeg", 120)));
        when(tracks.getTrack(id)).thenReturn(draft.publish());
        when(licenses.active(id, "buyer")).thenThrow(new IllegalStateException("timeout"));
        assertThrows(IllegalStateException.class, () -> service.download(id, audio, "buyer"));
        verifyNoInteractions(storage);
    }

    @Test
    void discardsUploadIfTrackWasPublishedDuringTransfer() throws Exception {
        when(tracks.getTrack(id)).thenReturn(draft);
        when(files.replaceDraft(eq(id), eq(0L), eq(audio), any())).thenThrow(new TrackStateException("published"));
        assertThrows(TrackStateException.class,
                () -> service.upload(id, audio, "audio/mpeg", 120, InputStream.nullInputStream()));
        verify(storage).delete(startsWith("tracks/" + id + "/audio/"));
    }
}
