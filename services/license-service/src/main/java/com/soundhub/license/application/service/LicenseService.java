package com.soundhub.license.application.service;

import com.soundhub.license.application.port.in.CheckLicense;
import com.soundhub.license.application.port.in.IssueLicense;
import com.soundhub.license.application.port.out.LicenseStore;
import com.soundhub.messaging.LicenseMessage;

import java.util.UUID;

public class LicenseService implements IssueLicense, CheckLicense {

    private final LicenseStore licenses;
    private final boolean simulateFailure;

    public LicenseService(LicenseStore licenses, boolean simulateFailure) {
        this.licenses = licenses;
        this.simulateFailure = simulateFailure;
    }

    @Override
    public boolean hasActiveLicense(UUID trackId, String uid) {
        return uid != null && !uid.isBlank() && licenses.hasActiveLicense(trackId, uid);
    }

    @Override
    public void issue(LicenseMessage request) {
        LicenseMessage result = simulateFailure
                ? request.result(null, "License issuance declined")
                : request.result(UUID.randomUUID(), null);
        licenses.saveResult(result);
    }
}
