package com.soundhub.catalog.application.port.out;

import com.soundhub.catalog.domain.model.MediaFile;
import java.io.IOException;
import java.io.InputStream;

public interface MediaStorage {
    void upload(MediaFile file, InputStream data) throws IOException;
    InputStream open(MediaFile file) throws IOException;
    void delete(String key) throws IOException;
}
