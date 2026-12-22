package com.soundhub.catalog.application.port.in;

import com.soundhub.catalog.domain.model.MediaFile.Kind;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

public interface TrackMedia {
    record Download(String contentType, long size, InputStream data, boolean preview) {}

    void upload(UUID id, Kind kind, String type, long size, InputStream data) throws IOException;
    Download download(UUID id, Kind kind, String uid, boolean allowPreview) throws IOException;
}
