package com.soundhub.catalog.application.port.out;

import java.io.IOException;
import java.io.InputStream;

public interface AudioPreview {
    byte[] firstThirtySeconds(String contentType, InputStream source) throws IOException;
}
