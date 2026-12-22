package com.soundhub.order.application.port.in;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ArtistSales {
    record Sale(UUID trackId, Instant soldAt, Instant refundedAt) {}
    List<Sale> forArtist(String uid);
}
