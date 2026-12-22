package com.soundhub.order.application.port.out;

import java.util.List;
import java.util.UUID;

public interface ArtistTracks {
    List<UUID> ownedBy(String uid);
}
