package com.soundhub.catalog.application.port.out;

import com.soundhub.catalog.domain.model.MediaFile;
import java.util.Optional;
import java.util.UUID;

public interface MediaRepository {
    Optional<MediaFile> find(UUID id, MediaFile.Kind kind);
    Optional<MediaFile> replaceDraft(UUID id, long version, MediaFile.Kind kind, MediaFile file);
}
