package com.soundhub.license.application.port.in;

import java.util.UUID;

public interface CheckLicense {
    boolean hasActiveLicense(UUID trackId, String uid);
}
