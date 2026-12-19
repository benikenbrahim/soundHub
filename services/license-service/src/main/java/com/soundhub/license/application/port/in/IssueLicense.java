package com.soundhub.license.application.port.in;

import com.soundhub.messaging.LicenseMessage;

public interface IssueLicense {
    void issue(LicenseMessage request);
}
