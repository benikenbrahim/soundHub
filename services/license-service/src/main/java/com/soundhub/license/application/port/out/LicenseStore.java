package com.soundhub.license.application.port.out;

import com.soundhub.messaging.LicenseMessage;

public interface LicenseStore {
    void saveResult(LicenseMessage result);
}
