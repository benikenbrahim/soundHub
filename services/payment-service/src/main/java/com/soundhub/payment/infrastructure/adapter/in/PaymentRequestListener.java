package com.soundhub.payment.infrastructure.adapter.in;

import com.soundhub.messaging.PaymentMessage;
import com.soundhub.messaging.Inbox;
import com.soundhub.messaging.PurchaseMessaging;
import com.soundhub.payment.application.port.in.HandlePaymentRequest;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class PaymentRequestListener {

    private final Inbox inbox;
    private final HandlePaymentRequest handler;

    public PaymentRequestListener(Inbox inbox, HandlePaymentRequest handler) {
        this.inbox = inbox;
        this.handler = handler;
    }

    // AUTO acknowledgement follows a successful database commit.
    @RabbitListener(queues = PurchaseMessaging.REQUESTS)
    public void receive(Message message) {
        inbox.receive(message, PaymentMessage.class, true, handler::handle);
    }
}
