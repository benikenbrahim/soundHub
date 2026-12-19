package com.soundhub.license.infrastructure.adapter.in;

import com.soundhub.license.application.port.in.IssueLicense;
import com.soundhub.messaging.LicenseMessage;
import com.soundhub.messaging.Inbox;
import com.soundhub.messaging.PurchaseMessaging;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class LicenseRequestListener {

    private final Inbox inbox;
    private final IssueLicense licenses;

    public LicenseRequestListener(Inbox inbox, IssueLicense licenses) {
        this.inbox = inbox;
        this.licenses = licenses;
    }

    @RabbitListener(queues = PurchaseMessaging.LICENSE_REQUESTS)
    public void receive(Message message) {
        inbox.receive(message, LicenseMessage.class, true, licenses::issue);
    }
}
