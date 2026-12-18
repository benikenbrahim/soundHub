package com.soundhub.payment.application.service;

import com.soundhub.messaging.PaymentMessage;
import com.soundhub.payment.application.port.in.HandlePaymentRequest;
import com.soundhub.payment.application.port.out.PaymentProcessor;
import com.soundhub.payment.application.port.out.PaymentStore;
import com.soundhub.payment.domain.PaymentDecision;

import java.util.UUID;

public class PaymentService implements HandlePaymentRequest {

    private final PaymentStore payments;
    private final PaymentProcessor processor;

    public PaymentService(PaymentStore payments, PaymentProcessor processor) {
        this.payments = payments;
        this.processor = processor;
    }

    @Override
    public void handle(PaymentMessage request) {
        UUID paymentId = UUID.randomUUID();
        if (!payments.claim(paymentId, request)) {
            return;
        }

        PaymentDecision decision = processor.process(request.orderId());
        String reason = switch (decision) {
            case APPROVED -> null;
            case DECLINED -> "Payment declined";
        };
        payments.complete(request.result(paymentId, reason));
    }
}
