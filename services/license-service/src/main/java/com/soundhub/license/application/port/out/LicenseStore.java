package com.soundhub.license.application.port.out;

import com.soundhub.messaging.LicenseMessage;

public interface LicenseStore {
    boolean hasActiveLicense(java.util.UUID trackId, String uid);
    void saveResult(LicenseMessage result);
}
