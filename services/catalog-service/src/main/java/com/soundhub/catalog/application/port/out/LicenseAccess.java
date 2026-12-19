package com.soundhub.catalog.application.port.out;

import java.util.UUID;

public interface LicenseAccess {
    boolean active(UUID trackId, String uid);
}
