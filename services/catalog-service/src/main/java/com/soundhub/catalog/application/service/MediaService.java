package com.soundhub.catalog.application.service;

import com.soundhub.catalog.application.port.in.QueryTracksUseCase;
import com.soundhub.catalog.application.port.in.TrackMedia;
import com.soundhub.catalog.application.port.out.AudioPreview;
import com.soundhub.catalog.application.port.out.LicenseAccess;
import com.soundhub.catalog.application.port.out.MediaRepository;
import com.soundhub.catalog.application.port.out.MediaStorage;
import com.soundhub.catalog.domain.exception.TrackStateException;
import com.soundhub.catalog.domain.model.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.UUID;

public class MediaService implements TrackMedia {
    private final QueryTracksUseCase tracks;
    private final MediaRepository files;
    private final MediaStorage storage;
    private final LicenseAccess licenses;
    private final AudioPreview previews;

    public MediaService(QueryTracksUseCase tracks, MediaRepository files, MediaStorage storage, LicenseAccess licenses,
                        AudioPreview previews) {
        this.tracks = tracks;
        this.files = files;
        this.storage = storage;
        this.licenses = licenses;
        this.previews = previews;
    }

    @Override
    public void upload(UUID id, MediaFile.Kind kind, String type, long size, InputStream data) throws IOException {
        Track track = tracks.getTrack(id);
        if (track.status() != TrackStatus.DRAFT) {
            throw new TrackStateException("Only drafts accept uploads.");
        }
        var file = new MediaFile("tracks/" + id + "/" + kind + "/" + UUID.randomUUID(), type, size);
        storage.upload(file, data);
        Optional<MediaFile> previous;
        try {
            previous = files.replaceDraft(id, track.version(), kind, file);
        } catch (RuntimeException e) {
            discard(file);
            throw e;
        }
        previous.ifPresent(this::discard);
    }

    private void discard(MediaFile file) {
        try {
            storage.delete(file.key());
        } catch (IOException e) {
            System.getLogger(MediaService.class.getName()).log(System.Logger.Level.WARNING,
                    "Could not delete unused object " + file.key());
        }
    }

    @Override
    public Download download(UUID id, MediaFile.Kind kind, String uid, boolean allowPreview) throws IOException {
        var file = files.find(id, kind).orElseThrow(() -> new java.util.NoSuchElementException("Missing file"));
        Track track = tracks.getTrack(id);
        if (track.status() != TrackStatus.PUBLISHED) {
            throw new TrackStateException("Only published files can be downloaded.");
        }
        if (kind == MediaFile.Kind.audio && track.metadata().classification() == TrackClassification.PREMIUM
                && !licenses.active(id, uid)) {
            if (!allowPreview) throw new SecurityException("Active license required.");
            try (var source = storage.open(file)) {
                byte[] clip = previews.firstThirtySeconds(file.contentType(), source);
                return new Download("audio/wav", clip.length, new ByteArrayInputStream(clip), true);
            }
        }
        return new Download(file.contentType(), file.size(), storage.open(file), false);
    }
}
