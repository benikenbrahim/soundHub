package com.soundhub.catalog.application.service;

import com.soundhub.catalog.application.port.in.QueryTracksUseCase;
import com.soundhub.catalog.application.port.out.*;
import com.soundhub.catalog.domain.exception.TrackStateException;
import com.soundhub.catalog.domain.model.*;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Optional;
import java.util.UUID;

import static com.soundhub.catalog.domain.model.MediaFile.Kind.audio;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MediaServiceTest {
    private final QueryTracksUseCase tracks = mock(QueryTracksUseCase.class);
    private final MediaStorage storage = mock(MediaStorage.class);
    private final MediaRepository files = mock(MediaRepository.class);
    private final LicenseAccess licenses = mock(LicenseAccess.class);
    private final AudioPreview previews = mock(AudioPreview.class);
    private final MediaService service = new MediaService(tracks, files, storage, licenses, previews);
    private final UUID id = UUID.randomUUID();
    private final Track draft = new Track(id, new TrackMetadata("Song", "Artist", "Pop", null,
            TrackClassification.PREMIUM), TrackStatus.DRAFT, java.time.Instant.now(), 0L);

    private MediaFile publishedAudio() {
        var file = new MediaFile("private", "audio/mpeg", 120);
        when(files.find(id, audio)).thenReturn(Optional.of(file));
        when(tracks.getTrack(id)).thenReturn(draft.publish());
        return file;
    }

    @Test
    void unlicensedFullRequestNeverOpensStorage() {
        publishedAudio();
        assertThrows(SecurityException.class, () -> service.download(id, audio, "listener", false));
        verifyNoInteractions(storage, previews);
    }

    @Test
    void lockedPlaybackReturnsOnlyEncodedClip() throws Exception {
        var file = publishedAudio();
        var source = new ByteArrayInputStream(new byte[120]);
        when(storage.open(file)).thenReturn(source);
        byte[] clip = {1, 2, 3};
        when(previews.firstThirtySeconds("audio/mpeg", source)).thenReturn(clip);
        var result = service.download(id, audio, "listener", true);
        assertTrue(result.preview());
        assertEquals("audio/wav", result.contentType());
        assertArrayEquals(clip, result.data().readAllBytes());
    }

    @Test
    void activeOwnerGetsOriginalEvenWithPreviewPreference() throws Exception {
        var file = publishedAudio();
        var source = new ByteArrayInputStream(new byte[120]);
        when(storage.open(file)).thenReturn(source);
        when(licenses.active(id, "buyer")).thenReturn(true);
        var result = service.download(id, audio, "buyer", true);
        assertFalse(result.preview());
        assertSame(source, result.data());
        verifyNoInteractions(previews);
    }

    @Test
    void neverOpensPremiumStorageWhenLicenseServiceIsUnavailable() {
        publishedAudio();
        when(licenses.active(id, "buyer")).thenThrow(new IllegalStateException("timeout"));
        assertThrows(IllegalStateException.class, () -> service.download(id, audio, "buyer", true));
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
