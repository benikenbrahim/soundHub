package com.soundhub.order.infrastructure.adapter.in.messaging;

import com.soundhub.messaging.PaymentCodec;
import com.soundhub.messaging.PaymentMessaging;
import com.soundhub.order.application.port.in.OrderPaymentUseCase;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class PaymentResultListener {

    private final PaymentCodec codec;
    private final OrderPaymentUseCase payments;

    public PaymentResultListener(PaymentCodec codec, OrderPaymentUseCase payments) {
        this.codec = codec;
        this.payments = payments;
    }

    @RabbitListener(queues = PaymentMessaging.RESULTS)
    public void receive(Message message) {
        payments.recordResult(codec.decode(message, false));
    }
}
