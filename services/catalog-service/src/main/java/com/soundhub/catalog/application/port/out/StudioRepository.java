package com.soundhub.catalog.application.port.out;

import com.soundhub.catalog.domain.model.PricingDraft;
import com.soundhub.catalog.domain.model.Track;
import java.util.List;
import java.util.UUID;

public interface StudioRepository {
    record Release(Track track, boolean audio, boolean cover, PricingDraft pricing) {}
    List<Release> ownedBy(String uid);
    void savePricing(UUID trackId, String uid, PricingDraft pricing);
}
