package com.soundhub.payment.infrastructure.adapter.in;

import com.soundhub.messaging.PaymentCodec;
import com.soundhub.messaging.PaymentMessaging;
import com.soundhub.payment.application.port.in.HandlePaymentRequest;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PaymentRequestListener {

    private final PaymentCodec codec;
    private final HandlePaymentRequest handler;

    public PaymentRequestListener(PaymentCodec codec, HandlePaymentRequest handler) {
        this.codec = codec;
        this.handler = handler;
    }

    // AUTO acknowledgement follows a successful database commit.
    @RabbitListener(queues = PaymentMessaging.REQUESTS)
    @Transactional
    public void receive(Message message) {
        handler.handle(codec.decode(message, true));
    }
}
