package com.soundhub.order.infrastructure.adapter.in.messaging;

import com.soundhub.messaging.CompensationMessage;
import com.soundhub.messaging.LicenseMessage;
import com.soundhub.messaging.PaymentMessage;
import com.soundhub.messaging.Inbox;
import com.soundhub.messaging.PurchaseMessaging;
import com.soundhub.order.application.port.in.PurchaseUseCase;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class PurchaseResultListener {

    private final Inbox inbox;
    private final PurchaseUseCase purchases;

    public PurchaseResultListener(Inbox inbox, PurchaseUseCase purchases) {
        this.inbox = inbox;
        this.purchases = purchases;
    }

    @RabbitListener(queues = PurchaseMessaging.COMPENSATION_RESULTS)
    public void confirmation(Message message) {
        inbox.receive(message, CompensationMessage.class, false, purchases::recordResult);
    }

    @RabbitListener(queues = PurchaseMessaging.RESULTS)
    public void receive(Message message) {
        inbox.receive(message, PaymentMessage.class, false, purchases::recordResult);
    }

    @RabbitListener(queues = PurchaseMessaging.LICENSE_RESULTS)
    public void receiveLicense(Message message) {
        inbox.receive(message, LicenseMessage.class, false, purchases::recordResult);
    }
}
