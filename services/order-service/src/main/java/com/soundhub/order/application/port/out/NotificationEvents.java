package com.soundhub.order.application.port.out;

import com.soundhub.messaging.PurchaseMessage;
import java.io.IOException;

public interface NotificationEvents {
    void publish(PurchaseMessage message, String ownerUid) throws IOException;
}
